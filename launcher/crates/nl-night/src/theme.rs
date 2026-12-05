use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};

const BUILTIN_DEFAULT_THEME_ID: &str = "default";

#[derive(Debug, Clone, PartialEq)]
pub struct NcThemeTokens {
    pub theme_name: String,
    pub background: [u8; 4],
    pub surface: [u8; 4],
    pub raised: [u8; 4],
    pub text_primary: [u8; 4],
    pub text_muted: [u8; 4],
    pub accent: [u8; 4],
    pub border: [u8; 4],
    pub border_radius: f32,
    pub transition_ms: u32,
}

impl Default for NcThemeTokens {
    fn default() -> Self {
        Self {
            theme_name: "NightClient".to_string(),
            background: [0x10, 0x12, 0x16, 0xFF],
            surface: [0x17, 0x1A, 0x20, 0xFF],
            raised: [0x22, 0x26, 0x2F, 0xFF],
            text_primary: [0xF4, 0xF6, 0xFB, 0xFF],
            text_muted: [0xA0, 0xA7, 0xB3, 0xFF],
            accent: [0xF4, 0xF6, 0xFB, 0xFF],
            border: [0xFF, 0xFF, 0xFF, 0x20],
            border_radius: 12.0,
            transition_ms: 220,
        }
    }
}

#[derive(Debug, Clone)]
pub struct InstalledNcTheme {
    pub id: String,
    pub name: String,
    pub path: Option<PathBuf>,
    pub tokens: NcThemeTokens,
}

pub fn parse_nc_tokens(source: &str) -> NcThemeTokens {
    let mut tokens = NcThemeTokens::default();
    let mut in_defaults = false;
    let mut awaiting_defaults_brace = false;
    let mut depth = 0i32;

    for raw_line in source.lines() {
        let line = strip_line_comment(raw_line).trim();
        if line.is_empty() {
            continue;
        }
        if !in_defaults {
            if awaiting_defaults_brace {
                awaiting_defaults_brace = false;
                if let Some(after_brace) = line.strip_prefix('{') {
                    in_defaults = true;
                    depth = 1;
                    process_defaults_fragment(
                        after_brace,
                        &mut tokens,
                        &mut in_defaults,
                        &mut depth,
                    );
                    continue;
                }
            }
            if let Some(after_kw) = line.strip_prefix("defaults") {
                let trimmed_rest = after_kw.trim_start();
                if let Some(after_brace) = trimmed_rest.strip_prefix('{') {
                    in_defaults = true;
                    depth = 1;
                    process_defaults_fragment(
                        after_brace,
                        &mut tokens,
                        &mut in_defaults,
                        &mut depth,
                    );
                } else if trimmed_rest.is_empty() {
                    awaiting_defaults_brace = true;
                }
            }
            continue;
        }

        process_defaults_fragment(line, &mut tokens, &mut in_defaults, &mut depth);
    }

    tokens
}

fn strip_line_comment(raw_line: &str) -> &str {
    let mut in_quotes = false;
    let mut escaped = false;
    for (idx, ch) in raw_line.char_indices() {
        if in_quotes {
            if escaped {
                escaped = false;
            } else if ch == '\\' {
                escaped = true;
            } else if ch == '"' {
                in_quotes = false;
            }
        } else if ch == '"' {
            in_quotes = true;
        } else if ch == '/' && raw_line[idx..].starts_with("//") {
            return &raw_line[..idx];
        }
    }
    raw_line
}

fn process_defaults_fragment(
    fragment: &str,
    tokens: &mut NcThemeTokens,
    in_defaults: &mut bool,
    depth: &mut i32,
) {
    let mut stmt = String::new();
    let mut in_quotes = false;
    let mut escaped = false;

    for ch in fragment.chars() {
        if in_quotes {
            if *depth == 1 {
                stmt.push(ch);
            }
            if escaped {
                escaped = false;
            } else if ch == '\\' {
                escaped = true;
            } else if ch == '"' {
                in_quotes = false;
            }
            continue;
        }

        match ch {
            '"' => {
                in_quotes = true;
                if *depth == 1 {
                    stmt.push(ch);
                }
            }
            '{' => {
                if *depth == 1 {
                    apply_nc_declaration(&stmt, tokens);
                }
                stmt.clear();
                *depth += 1;
            }
            '}' => {
                if *depth == 1 {
                    apply_nc_declaration(&stmt, tokens);
                }
                stmt.clear();
                *depth -= 1;
                if *depth <= 0 {
                    *in_defaults = false;
                    return;
                }
            }
            ';' => {
                if *depth == 1 {
                    apply_nc_declaration(&stmt, tokens);
                }
                stmt.clear();
            }
            _ => {
                if *depth == 1 {
                    stmt.push(ch);
                }
            }
        }
    }

    if *depth == 1 {
        apply_nc_declaration(&stmt, tokens);
    }
}

fn apply_nc_declaration(stmt: &str, tokens: &mut NcThemeTokens) {
    let Some((k, v)) = stmt.split_once('=') else {
        return;
    };
    let key = k.trim();
    let raw_val = v.trim().trim_end_matches(';').trim();
    let val = raw_val
        .strip_prefix('"')
        .and_then(|s| s.strip_suffix('"'))
        .unwrap_or(raw_val);

    match key {
        "themeName" if !val.is_empty() => tokens.theme_name = val.to_string(),
        "background" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.background = c;
            }
        }
        "surface" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.surface = c;
            }
        }
        "raised" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.raised = c;
            }
        }
        "color" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.text_primary = c;
            }
        }
        "muted" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.text_muted = c;
            }
        }
        "accent" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.accent = c;
            }
        }
        "borderColor" => {
            if let Some(c) = parse_hex_rgba(val) {
                tokens.border = c;
            }
        }
        "borderRadius" => {
            if let Ok(r) = val.trim_end_matches("px").trim().parse::<f32>()
                && r.is_finite()
            {
                tokens.border_radius = r.clamp(4.0, 20.0);
            }
        }
        "transitionDuration" => {
            if let Ok(ms) = val.trim_end_matches("ms").trim().parse::<u32>() {
                tokens.transition_ms = ms.clamp(80, 400);
            }
        }
        _ => {}
    }
}

fn parse_hex_rgba(raw: &str) -> Option<[u8; 4]> {
    let hex = raw.trim().strip_prefix('#')?;
    if !hex.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    match hex.len() {
        6 => {
            let r = u8::from_str_radix(&hex[0..2], 16).ok()?;
            let g = u8::from_str_radix(&hex[2..4], 16).ok()?;
            let b = u8::from_str_radix(&hex[4..6], 16).ok()?;
            Some([r, g, b, 0xFF])
        }
        8 => {
            let r = u8::from_str_radix(&hex[0..2], 16).ok()?;
            let g = u8::from_str_radix(&hex[2..4], 16).ok()?;
            let b = u8::from_str_radix(&hex[4..6], 16).ok()?;
            let a = u8::from_str_radix(&hex[6..8], 16).ok()?;
            Some([r, g, b, a])
        }
        _ => None,
    }
}

fn is_nc_file(path: &Path) -> bool {
    path.is_file()
        && path
            .extension()
            .and_then(|e| e.to_str())
            .is_some_and(|e| e.eq_ignore_ascii_case("nc"))
}

fn path_sort_key(path: &Path) -> (String, String) {
    let name = path
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_string();
    (name.to_ascii_lowercase(), name)
}

fn allocate_unique_id(base: &str, used_ids: &mut HashSet<String>) -> String {
    let candidate = if base.is_empty() { "custom" } else { base };
    if used_ids.insert(candidate.to_string()) {
        return candidate.to_string();
    }
    let mut suffix = 2usize;
    loop {
        let next = format!("{candidate}-{suffix}");
        if used_ids.insert(next.clone()) {
            return next;
        }
        suffix += 1;
    }
}

pub fn list_installed_themes(themes_dir: &Path) -> Vec<InstalledNcTheme> {
    let mut themes = vec![InstalledNcTheme {
        id: BUILTIN_DEFAULT_THEME_ID.to_string(),
        name: "NightClient".to_string(),
        path: None,
        tokens: NcThemeTokens::default(),
    }];
    let mut used_ids = HashSet::from([BUILTIN_DEFAULT_THEME_ID.to_string()]);

    let Ok(entries) = fs::read_dir(themes_dir) else {
        return themes;
    };

    let mut nc_files: Vec<PathBuf> = Vec::new();
    let mut theme_dirs: Vec<PathBuf> = Vec::new();
    for entry in entries.flatten() {
        let p = entry.path();
        if is_nc_file(&p) {
            nc_files.push(p);
        } else if p.is_dir() {
            theme_dirs.push(p);
        }
    }

    nc_files.sort_by_key(|p| path_sort_key(p));
    theme_dirs.sort_by_key(|p| path_sort_key(p));

    for p in nc_files {
        if let Ok(src) = fs::read_to_string(&p) {
            let tokens = parse_nc_tokens(&src);
            let stem = p
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("custom")
                .to_string();
            let name = if tokens.theme_name == "NightClient" {
                stem.clone()
            } else {
                tokens.theme_name.clone()
            };
            let id = allocate_unique_id(&stem, &mut used_ids);
            themes.push(InstalledNcTheme {
                id,
                name,
                path: Some(p),
                tokens,
            });
        }
    }

    for p in theme_dirs {
        let defaults = p.join("theme-defaults.nc");
        if defaults.is_file()
            && let Ok(src) = fs::read_to_string(&defaults)
        {
            let tokens = parse_nc_tokens(&src);
            let dir_name = p
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("custom")
                .to_string();
            let name = if tokens.theme_name == "NightClient" {
                dir_name.clone()
            } else {
                tokens.theme_name.clone()
            };
            let id = allocate_unique_id(&dir_name, &mut used_ids);
            themes.push(InstalledNcTheme {
                id,
                name,
                path: Some(defaults),
                tokens,
            });
        }
    }

    themes
}

fn normalized_theme_stem(source: &Path, tokens: &NcThemeTokens) -> String {
    let raw_name = source
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("custom.nc");
    let raw_stem = match raw_name.rsplit_once('.') {
        Some((stem, ext)) if ext.eq_ignore_ascii_case("nc") => stem,
        _ => raw_name,
    };

    let mut stem = if raw_stem
        .trim_matches(|c: char| c == '.' || c.is_whitespace())
        .is_empty()
    {
        String::new()
    } else {
        nl_platform::sanitize_filename(raw_stem)
    };

    let collides_with_default = stem.eq_ignore_ascii_case(BUILTIN_DEFAULT_THEME_ID);
    if stem.is_empty() || collides_with_default {
        let fallback_name = Some(tokens.theme_name.as_str())
            .filter(|n| {
                *n != "NightClient"
                    && !n
                        .trim_matches(|c: char| c == '.' || c.is_whitespace())
                        .is_empty()
            })
            .map(nl_platform::sanitize_filename)
            .filter(|candidate| !candidate.eq_ignore_ascii_case(BUILTIN_DEFAULT_THEME_ID));
        stem = fallback_name.unwrap_or_else(|| {
            if collides_with_default {
                "default-custom".to_string()
            } else {
                "custom".to_string()
            }
        });
    }

    stem
}

pub fn install_nc_theme_file(source: &Path, themes_dir: &Path) -> Result<InstalledNcTheme, String> {
    if !source.is_file() {
        return Err("Theme file does not exist".into());
    }
    let content = fs::read_to_string(source).map_err(|e| e.to_string())?;
    let tokens = parse_nc_tokens(&content);
    fs::create_dir_all(themes_dir).map_err(|e| e.to_string())?;

    let stem = normalized_theme_stem(source, &tokens);
    let dest = themes_dir.join(format!("{stem}.nc"));
    nl_platform::atomic_write(&dest, content.as_bytes()).map_err(|e| e.to_string())?;

    if let Some(installed) = list_installed_themes(themes_dir)
        .into_iter()
        .find(|t| t.path.as_deref() == Some(dest.as_path()))
    {
        return Ok(installed);
    }

    let name = if tokens.theme_name == "NightClient" {
        stem.clone()
    } else {
        tokens.theme_name.clone()
    };
    Ok(InstalledNcTheme {
        id: stem,
        name,
        path: Some(dest),
        tokens,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_real_nightclient_defaults_block() {
        let sample = r#"
defaults {
  themeName = "Obsidian Dusk"
  background = #0E1015
  surface = #161922
  raised = #202533
  color = #F1F4FA
  muted = #8E97A8
  accent = #DCE6FF
  borderColor = #FFFFFF18
  borderRadius = 10px
  transitionDuration = 200ms
}
"#;
        let t = parse_nc_tokens(sample);
        assert_eq!(t.theme_name, "Obsidian Dusk");
        assert_eq!(t.background, [0x0E, 0x10, 0x15, 0xFF]);
        assert_eq!(t.border, [0xFF, 0xFF, 0xFF, 0x18]);
        assert_eq!(t.border_radius, 10.0);
        assert_eq!(t.transition_ms, 200);
    }

    #[test]
    fn parses_semicolon_quoted_single_line_defaults_and_rejects_nan() {
        let semi_sample = r##"
defaults {
  themeName = "Obsidian Dusk";
  background = "#0E1015";
  borderRadius = NaNpx;
}
"##;
        let t = parse_nc_tokens(semi_sample);
        assert_eq!(t.theme_name, "Obsidian Dusk");
        assert_eq!(t.background, [0x0E, 0x10, 0x15, 0xFF]);
        assert_eq!(t.border_radius, NcThemeTokens::default().border_radius);

        let single_line = r##"
defaults { themeName = "Inline"; background = "#112233"; borderRadius = NaN }
style button {
  background = #00000000
}
"##;
        let t2 = parse_nc_tokens(single_line);
        assert_eq!(t2.theme_name, "Inline");
        assert_eq!(t2.background, [0x11, 0x22, 0x33, 0xFF]);
        assert!(t2.border_radius.is_finite());
    }

    #[test]
    fn parse_hex_rgba_handles_multibyte_utf8_without_panicking() {
        assert_eq!(parse_hex_rgba("#あい"), None);
        assert_eq!(parse_hex_rgba("#aцвa"), None);
        assert_eq!(parse_hex_rgba("#🎨🎨"), None);
        assert_eq!(parse_hex_rgba("#aa€€"), None);
        assert_eq!(parse_hex_rgba("#+1+2+3"), None);

        let sample = "defaults {\n  background = #あい\n  accent = #🎨🎨\n}\n";
        let t = parse_nc_tokens(sample);
        assert_eq!(t.background, NcThemeTokens::default().background);
        assert_eq!(t.accent, NcThemeTokens::default().accent);
    }

    #[test]
    fn install_and_list_avoid_default_collision_and_normalize_extensions() {
        let dir = tempfile::tempdir().unwrap();
        let src_dir = dir.path().join("src");
        let themes_dir = dir.path().join("themes");
        fs::create_dir_all(&src_dir).unwrap();

        // Importing default.nc must not collide with built-in "default".
        let default_src = src_dir.join("default.nc");
        fs::write(
            &default_src,
            "defaults {\n  themeName = \"Lantern\"\n  background = #123456\n}\n",
        )
        .unwrap();
        let imported = install_nc_theme_file(&default_src, &themes_dir).unwrap();
        assert_ne!(imported.id, "default");
        assert_eq!(imported.id, "Lantern");

        // Importing uppercase .NC normalizes extension and appears in list_installed_themes.
        let upper_src = src_dir.join("MyTheme.NC");
        fs::write(&upper_src, "defaults {\n  themeName = \"Upper\"\n}\n").unwrap();
        let upper = install_nc_theme_file(&upper_src, &themes_dir).unwrap();
        assert_eq!(upper.id, "MyTheme");
        assert_eq!(
            upper.path.as_deref().and_then(|p| p.extension()).and_then(|e| e.to_str()),
            Some("nc")
        );

        // Importing dot-prefixed ..nc gets a valid .nc filename and appears in list_installed_themes.
        let dot_src = src_dir.join("..nc");
        fs::write(&dot_src, "defaults {\n  background = #223344\n}\n").unwrap();
        let dotted = install_nc_theme_file(&dot_src, &themes_dir).unwrap();
        assert_eq!(dotted.id, "custom");

        // Pre-existing default.nc and colliding dir/file themes get unique IDs.
        fs::write(
            themes_dir.join("default.nc"),
            "defaults {\n  themeName = \"Manual Default\"\n}\n",
        )
        .unwrap();
        fs::create_dir_all(themes_dir.join("MyTheme")).unwrap();
        fs::write(
            themes_dir.join("MyTheme").join("theme-defaults.nc"),
            "defaults {\n  themeName = \"MyTheme Dir\"\n}\n",
        )
        .unwrap();
        fs::write(
            themes_dir.join("UpperOnly.NC"),
            "defaults {\n  themeName = \"Upper Only\"\n}\n",
        )
        .unwrap();

        let listed = list_installed_themes(&themes_dir);
        assert_eq!(listed[0].id, "default");
        assert!(listed[0].path.is_none());

        let unique_ids: HashSet<&str> = listed.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(unique_ids.len(), listed.len());
        assert!(listed.iter().any(|t| t.id == imported.id));
        assert!(listed.iter().any(|t| t.id == upper.id));
        assert!(listed.iter().any(|t| t.id == dotted.id));
        assert!(listed.iter().any(|t| t.id == "UpperOnly"));
    }
}
