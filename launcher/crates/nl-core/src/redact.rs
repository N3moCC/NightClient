use regex::{Captures, Regex};
use std::sync::OnceLock;

fn replace_quoted_or_unquoted(re: &Regex, input: &str) -> String {
    re.replace_all(input, |caps: &Captures| {
        let prefix = &caps[1];
        if let Some(open) = caps.get(2) {
            let close = caps.get(3).map_or("", |m| m.as_str());
            format!("{prefix}{}[REDACTED]{close}", open.as_str())
        } else if let Some(open) = caps.get(4) {
            let close = caps.get(5).map_or("", |m| m.as_str());
            format!("{prefix}{}[REDACTED]{close}", open.as_str())
        } else if let Some(open) = caps.get(6) {
            let close = caps.get(7).map_or("", |m| m.as_str());
            format!("{prefix}{}[REDACTED]{close}", open.as_str())
        } else {
            let sep = caps.get(8).map_or("", |m| m.as_str());
            format!("{prefix}{sep}[REDACTED]")
        }
    })
    .into_owned()
}

fn redact_text_inner(input: &str) -> String {
    static CLI_TOKEN_ARG_RE: OnceLock<Regex> = OnceLock::new();
    static KV_TOKEN_RE: OnceLock<Regex> = OnceLock::new();
    static XBL_RE: OnceLock<Regex> = OnceLock::new();
    static BEARER_RE: OnceLock<Regex> = OnceLock::new();
    static SESSION_RE: OnceLock<Regex> = OnceLock::new();
    static JWT_RE: OnceLock<Regex> = OnceLock::new();

    let re_cli = CLI_TOKEN_ARG_RE.get_or_init(|| {
        Regex::new(
            r#"(?i)(--(?:access|refresh)[_-]?token(?:[ \t]*=[ \t]*|(?:\\?["'])?(?:,\s*|\s+)))(?:(\\")(?:\\[^"\r\n]|[^"\\\r\n])+((?:\\")?)|(")[^"\r\n]+("?)|(')[^'\r\n]+('?)|(?:\[REDACTED(?:_[A-Z]+)?\]|[^\s"'\\,\]})&;<>]+))"#,
        )
        .unwrap()
    });
    let re_kv = KV_TOKEN_RE.get_or_init(|| {
        Regex::new(
            r#"(?i)((?:access|refresh)[_-]?token(?:\\?["'])?[ \t]*[:=])(?:(\s*\\")(?:\\[^"\r\n]|[^"\\\r\n])+((?:\\")?)|(\s*")[^"\r\n]+("?)|(\s*')[^'\r\n]+('?)|([ \t]*)(?:\[REDACTED(?:_[A-Z]+)?\]|[^\s"'\\,\]})&;<>]+))"#,
        )
        .unwrap()
    });
    let re_xbl = XBL_RE.get_or_init(|| {
        Regex::new(
            r#"(?i)(\bXBL3\.0[ \t]+)(?:x=[^\s"',;\]})<>\\]+;(?:[A-Za-z0-9\-_.~+/=!*$%]+|\[REDACTED(?:_[A-Z]+)?\])|\[REDACTED\])"#,
        )
        .unwrap()
    });
    let re_bearer = BEARER_RE.get_or_init(|| {
        Regex::new(r"(?i)(\bBearer[ \t]+)(?:\[REDACTED(?:_[A-Z]+)?\]|[A-Za-z0-9\-_.~+/=!*$%]+)")
            .unwrap()
    });
    let re_session = SESSION_RE.get_or_init(|| {
        Regex::new(
            r"(?i)(\btoken:)(?:\[REDACTED(?:_[A-Z]+)?\]|[A-Za-z0-9\-_.~+/=!*$%]+)(:[A-Za-z0-9\-]+)",
        )
        .unwrap()
    });
    let re_jwt = JWT_RE.get_or_init(|| {
        Regex::new(
            r"eyJ[A-Za-z0-9_-]{10,}\.(?:[A-Za-z0-9_-]*\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]{8,}|[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})",
        )
        .unwrap()
    });

    let step1 = replace_quoted_or_unquoted(re_cli, input);
    let step2 = replace_quoted_or_unquoted(re_kv, &step1);
    let step3 = re_xbl.replace_all(&step2, "${1}[REDACTED]");
    let step4 = re_bearer.replace_all(&step3, "${1}[REDACTED]");
    let step5 = re_session.replace_all(&step4, "${1}[REDACTED]${2}");
    re_jwt.replace_all(&step5, "[REDACTED_JWT]").into_owned()
}

pub fn redact_log_line(line: &str) -> String {
    redact_text_inner(line)
}

pub fn redact_log_text(text: &str) -> String {
    redact_text_inner(text)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn redacts_tokens_and_jwts() {
        let sample = "Launching with --accessToken eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.signature123456 --username Steve";
        let clean = redact_log_line(sample);
        assert!(!clean.contains("signature123456"));
        assert!(clean.contains("--accessToken [REDACTED]"));
        assert!(clean.contains("--username Steve"));

        let bearer = "Authorization: Bearer super_secret_token_999";
        assert_eq!(redact_log_line(bearer), "Authorization: Bearer [REDACTED]");
    }

    #[test]
    fn redacts_json_oauth_java_list_quoted_and_multiline_tokens() {
        let json = r#"{"accessToken": "tok_camel_1", "accessToken":"tok_camel_2", "access_token": "EwB+secret/1!==", "refresh_token": "M.C5_ref+2/3=="}"#;
        let clean_json = redact_log_line(json);
        assert_eq!(
            clean_json,
            r#"{"accessToken": "[REDACTED]", "accessToken":"[REDACTED]", "access_token": "[REDACTED]", "refresh_token": "[REDACTED]"}"#
        );

        let escaped = r#"Body: {\"access_token\":\"EwB+esc/1==\",\"refresh_token\":\"M.C5_esc\"}"#;
        assert_eq!(
            redact_log_line(escaped),
            r#"Body: {\"access_token\":\"[REDACTED]\",\"refresh_token\":\"[REDACTED]\"}"#
        );

        let java_list = "[--version, 1.21.4, --accessToken, EwB+list/secret==, --username, Steve]";
        assert_eq!(
            redact_log_line(java_list),
            "[--version, 1.21.4, --accessToken, [REDACTED], --username, Steve]"
        );
        assert_eq!(
            redact_log_line("[--accessToken, EwB+tail/secret==]"),
            "[--accessToken, [REDACTED]]"
        );

        let quoted = r#"Cmd: "--accessToken" "EwB+quoted/secret==" "--username" "Steve""#;
        assert_eq!(
            redact_log_line(quoted),
            r#"Cmd: "--accessToken" "[REDACTED]" "--username" "Steve""#
        );

        let multiline = "--username\nSteve\n--accessToken\nEwB+multi/secret==\n--uuid\n1234";
        assert_eq!(
            redact_log_text(multiline),
            "--username\nSteve\n--accessToken\n[REDACTED]\n--uuid\n1234"
        );

        let form = "grant_type=refresh_token&refresh_token=M.C5_form%2Btok%3D%3D&scope=XboxLive.signin";
        assert_eq!(
            redact_log_line(form),
            "grant_type=refresh_token&refresh_token=[REDACTED]&scope=XboxLive.signin"
        );

        // Idempotency across repeated redaction passes.
        assert_eq!(redact_log_text(&redact_log_text(java_list)), redact_log_text(java_list));
        assert_eq!(redact_log_text(&redact_log_text(json)), redact_log_text(json));
    }

    #[test]
    fn redacts_base64_bearer_session_jwe_and_xbl_tokens() {
        let ms_bearer = "Authorization: Bearer EwB4A+abc/def~123!456*789$0%2B==";
        assert_eq!(
            redact_log_line(ms_bearer),
            "Authorization: Bearer [REDACTED]"
        );
        assert_eq!(
            redact_log_line(&redact_log_line(ms_bearer)),
            "Authorization: Bearer [REDACTED]"
        );

        let b64_session = "--session token:abc+def/ghi==:550e8400-e29b-41d4-a716-446655440000 --username Steve";
        assert_eq!(
            redact_log_line(b64_session),
            "--session token:[REDACTED]:550e8400-e29b-41d4-a716-446655440000 --username Steve"
        );

        let jwe_full = "Payload: eyJhbGciOiJSU0EtT0FFUCJ9.encKey12345678.iv1234567890.secretCiphertext999.authTag12345678";
        let clean_jwe_full = redact_log_line(jwe_full);
        assert_eq!(clean_jwe_full, "Payload: [REDACTED_JWT]");

        let jwe_dir = "Payload: eyJhbGciOiJkaXIiLCJlbmMiOiJBMjU2R0NNIn0..iv1234567890.secretCiphertext999.authTag12345678";
        let clean_jwe_dir = redact_log_line(jwe_dir);
        assert_eq!(clean_jwe_dir, "Payload: [REDACTED_JWT]");

        let xbl_hdr = "Authorization: XBL3.0 x=1234567890123456789;EwB+xsts/secret!==";
        assert_eq!(redact_log_line(xbl_hdr), "Authorization: XBL3.0 [REDACTED]");
        let xbl_json = r#"{"identityToken":"XBL3.0 x=987654321;eyJhbGciOiJkaXIifQ..iv12345678.ct12345678.tag12345678"}"#;
        assert_eq!(
            redact_log_line(xbl_json),
            r#"{"identityToken":"XBL3.0 [REDACTED]"}"#
        );
    }
}
