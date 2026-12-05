use crate::icons::{SVG_CHEVRON_DOWN, SVG_CHEVRON_RIGHT, SVG_EXTERNAL, icon_svg};
use crate::theme::{FONT_MONO, FONT_SANS, FONT_SANS_MEDIUM, Palette, TextExt};
use iced::alignment::{Horizontal, Vertical};
use iced::font::{Family, Stretch, Style, Weight};
use iced::widget::{Button, Column, Row, Space, column, container, image, rich_text, row, span, text};
use iced::{Alignment, Background, Border, Color, Element, Font, Length, Padding};
use std::collections::{HashMap, HashSet};
use std::sync::OnceLock;

const MAX_HTML_TAG_LEN: usize = 2048;
const SENTINEL_CENTER_ON: &str = "\x1eCENTER_ON\x1e";
const SENTINEL_CENTER_OFF: &str = "\x1eCENTER_OFF\x1e";

fn resolved_italic_fonts() -> (Font, Font) {
    static ITALIC_FONTS: OnceLock<(Font, Font)> = OnceLock::new();
    *ITALIC_FONTS.get_or_init(detect_italic_fonts)
}

fn map_fontdb_weight(weight: u16) -> Weight {
    match weight {
        0..=150 => Weight::Thin,
        151..=250 => Weight::ExtraLight,
        251..=350 => Weight::Light,
        351..=450 => Weight::Normal,
        451..=550 => Weight::Medium,
        551..=650 => Weight::Semibold,
        651..=750 => Weight::Bold,
        751..=850 => Weight::ExtraBold,
        _ => Weight::Black,
    }
}

fn detect_italic_fonts() -> (Font, Font) {
    use iced::advanced::graphics::text::cosmic_text::fontdb;
    use iced::advanced::graphics::text::font_system;

    fn find_slanted_face(
        db: &fontdb::Database,
        family_name: &str,
        bold: bool,
    ) -> Option<(Style, Weight)> {
        let target_weight: u16 = if bold { 680 } else { 400 };
        let mut best: Option<(u8, u16, Style, Weight)> = None;
        for face in db.faces() {
            if face.stretch != fontdb::Stretch::Normal {
                continue;
            }
            let (style_rank, iced_style) = match face.style {
                fontdb::Style::Italic => (0u8, Style::Italic),
                fontdb::Style::Oblique => (1u8, Style::Oblique),
                fontdb::Style::Normal => continue,
            };
            if !face.families.iter().any(|(name, _)| name == family_name) {
                continue;
            }
            let weight_diff = face.weight.0.abs_diff(target_weight);
            let candidate = (
                style_rank,
                weight_diff,
                iced_style,
                map_fontdb_weight(face.weight.0),
            );
            if best.is_none_or(|(br, bw, _, _)| (style_rank, weight_diff) < (br, bw)) {
                best = Some(candidate);
            }
        }
        best.map(|(_, _, style, weight)| (style, weight))
    }

    const PREFERRED_FAMILIES: &[&str] = &[
        "Geist",
        "Inter",
        "Segoe UI",
        "SF Pro Text",
        "Helvetica Neue",
        "Noto Sans",
        "Open Sans",
        "Roboto",
        "Ubuntu",
        "Cantarell",
        "Liberation Sans",
        "DejaVu Sans",
        "Arial",
        "FreeSans",
    ];

    let Ok(mut fs) = font_system().write() else {
        return (FONT_SANS, FONT_SANS_MEDIUM);
    };
    let db = fs.raw().db();

    for &family in PREFERRED_FAMILIES {
        if let Some((style, weight)) = find_slanted_face(db, family, false) {
            let (bold_style, bold_weight) =
                find_slanted_face(db, family, true).unwrap_or((style, Weight::Bold));
            return (
                Font {
                    family: Family::Name(family),
                    weight,
                    stretch: Stretch::Normal,
                    style,
                },
                Font {
                    family: Family::Name(family),
                    weight: bold_weight,
                    stretch: Stretch::Normal,
                    style: bold_style,
                },
            );
        }
    }

    let mut fallback: Option<(u8, u8, String)> = None;
    for face in db.faces() {
        if face.monospaced || face.stretch != fontdb::Stretch::Normal {
            continue;
        }
        let style_rank = match face.style {
            fontdb::Style::Italic => 0u8,
            fontdb::Style::Oblique => 1u8,
            fontdb::Style::Normal => continue,
        };
        let Some((fam_name, _)) = face.families.first() else {
            continue;
        };
        let lower = fam_name.to_ascii_lowercase();
        if lower.contains("emoji")
            || lower.contains("symbol")
            || lower.contains("icon")
            || lower.contains("dingbat")
            || lower.contains("math")
        {
            continue;
        }
        let sans_rank = u8::from(!lower.contains("sans"));
        if fallback
            .as_ref()
            .is_none_or(|(sr, st, _)| (sans_rank, style_rank) < (*sr, *st))
        {
            fallback = Some((sans_rank, style_rank, fam_name.clone()));
        }
    }

    if let Some((_, _, fam_name)) = fallback {
        let regular = find_slanted_face(db, &fam_name, false);
        let bold = find_slanted_face(db, &fam_name, true);
        if let Some((style, weight)) = regular {
            let (bold_style, bold_weight) = bold.unwrap_or((style, Weight::Bold));
            let static_name: &'static str = Box::leak(fam_name.into_boxed_str());
            return (
                Font {
                    family: Family::Name(static_name),
                    weight,
                    stretch: Stretch::Normal,
                    style,
                },
                Font {
                    family: Family::Name(static_name),
                    weight: bold_weight,
                    stretch: Stretch::Normal,
                    style: bold_style,
                },
            );
        }
    }

    (FONT_SANS, FONT_SANS_MEDIUM)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CalloutKind {
    Note,
    Tip,
    Important,
    Warning,
    Caution,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct InlineSpan {
    pub text: String,
    pub bold: bool,
    pub italic: bool,
    pub code: bool,
    pub strike: bool,
    pub link: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ListItem {
    pub checked: Option<bool>,
    pub indent: u8,
    pub spans: Vec<InlineSpan>,
}

#[derive(Debug, Clone)]
pub struct RemoteImage {
    pub handle: image::Handle,
    pub width: u32,
    pub height: u32,
}

pub fn fit_image_size(src_w: u32, src_h: u32, max_w: f32, max_h: f32) -> (f32, f32) {
    if src_w == 0 || src_h == 0 || max_w <= 0.0 || max_h <= 0.0 {
        return (max_w.max(1.0), max_h.max(1.0));
    }
    let sw = src_w as f32;
    let sh = src_h as f32;
    let scale = (max_w / sw).min(max_h / sh).min(1.0);
    ((sw * scale).round().max(1.0), (sh * scale).round().max(1.0))
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct InlineMediaItem {
    pub url: String,
    pub alt: String,
    pub link: Option<String>,
    pub width_attr: Option<u32>,
    pub height_attr: Option<u32>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum MdBlock {
    Heading {
        level: u8,
        spans: Vec<InlineSpan>,
    },
    Paragraph {
        spans: Vec<InlineSpan>,
        centered: bool,
    },
    CodeBlock {
        lang: Option<String>,
        code: String,
    },
    Blockquote {
        callout: Option<CalloutKind>,
        blocks: Vec<MdBlock>,
    },
    List {
        ordered: bool,
        items: Vec<ListItem>,
    },
    Table {
        headers: Vec<Vec<InlineSpan>>,
        rows: Vec<Vec<Vec<InlineSpan>>>,
    },
    Details {
        id: usize,
        summary: String,
        blocks: Vec<MdBlock>,
    },
    MediaRow {
        items: Vec<InlineMediaItem>,
        centered: bool,
    },
    BadgeRow {
        items: Vec<(String, String)>,
        centered: bool,
    },
    Divider,
}

pub fn parse_modrinth_markdown(raw: &str) -> Vec<MdBlock> {
    let stripped = strip_comments_and_ignored_blocks(raw);
    let mut details_counter = 0usize;
    parse_blocks(&stripped, &mut details_counter)
}

pub fn extract_image_urls(blocks: &[MdBlock]) -> Vec<String> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    collect_images_rec(blocks, &mut seen, &mut out);
    out
}

fn collect_images_rec(blocks: &[MdBlock], seen: &mut HashSet<String>, out: &mut Vec<String>) {
    for b in blocks {
        match b {
            MdBlock::MediaRow { items, .. } => {
                for item in items {
                    if !is_svg_badge_url(&item.url)
                        && !is_non_raster_url(&item.url)
                        && seen.insert(item.url.clone())
                    {
                        out.push(item.url.clone());
                    }
                }
            }
            MdBlock::Blockquote { blocks, .. } | MdBlock::Details { blocks, .. } => {
                collect_images_rec(blocks, seen, out);
            }
            _ => {}
        }
    }
}

#[derive(Debug, Clone, Copy)]
struct FenceState {
    ch: u8,
    len: usize,
    quote_depth: usize,
}

fn parse_line_prefix(s: &str, line_start: usize) -> (usize, usize) {
    let bytes = s.as_bytes();
    let mut i = line_start;
    let mut quote_depth = 0usize;
    while i < bytes.len() {
        match bytes[i] {
            b' ' | b'\t' => i += 1,
            b'>' => {
                quote_depth += 1;
                i += 1;
            }
            _ => break,
        }
    }
    (i, quote_depth)
}

fn try_open_fence(s: &str, pos: usize, quote_depth: usize) -> Option<(FenceState, usize)> {
    let bytes = s.as_bytes();
    let ch = *bytes.get(pos)?;
    if ch != b'`' && ch != b'~' {
        return None;
    }
    let len = bytes[pos..].iter().take_while(|&&b| b == ch).count();
    if len < 3 {
        return None;
    }
    let line_end = s[pos + len..]
        .find('\n')
        .map_or(bytes.len(), |r| pos + len + r);
    // CommonMark forbids backticks in backtick fence info strings, preventing single-line ```foo``` from opening a fence.
    if ch == b'`' && bytes[pos + len..line_end].contains(&b'`') {
        return None;
    }
    Some((
        FenceState {
            ch,
            len,
            quote_depth,
        },
        pos + len,
    ))
}

fn is_closing_fence(s: &str, pos: usize, fence: FenceState) -> bool {
    let bytes = s.as_bytes();
    if bytes.get(pos) != Some(&fence.ch) {
        return false;
    }
    let count = bytes[pos..].iter().take_while(|&&b| b == fence.ch).count();
    if count < fence.len {
        return false;
    }
    let line_end = s[pos + count..]
        .find('\n')
        .map_or(bytes.len(), |r| pos + count + r);
    bytes[pos + count..line_end]
        .iter()
        .all(|&b| b == b' ' || b == b'\t')
}

fn find_inline_code_end(s: &str, start: usize) -> Option<usize> {
    let bytes = s.as_bytes();
    if bytes.get(start) != Some(&b'`') {
        return None;
    }
    let ticks = bytes[start..].iter().take_while(|&&b| b == b'`').count();
    let mut i = start + ticks;
    while i < bytes.len() {
        if bytes[i] == b'\n' {
            let mut j = i + 1;
            while j < bytes.len() && (bytes[j] == b' ' || bytes[j] == b'\t') {
                j += 1;
            }
            if j < bytes.len() && bytes[j] == b'\n' {
                return None;
            }
            i += 1;
            continue;
        }
        if bytes[i] == b'`' {
            let run = bytes[i..].iter().take_while(|&&b| b == b'`').count();
            if run == ticks {
                return Some(i + run);
            }
            i += run;
            continue;
        }
        i += 1;
    }
    None
}

fn compute_code_ranges(input: &str) -> Vec<(usize, usize)> {
    let bytes = input.as_bytes();
    let mut ranges = Vec::new();
    let mut i = 0usize;
    let mut at_line_start = true;
    let mut fence: Option<(FenceState, usize)> = None;

    while i < bytes.len() {
        if at_line_start {
            let (content_pos, qdepth) = parse_line_prefix(input, i);
            if let Some((f, fence_start)) = fence {
                if qdepth < f.quote_depth {
                    ranges.push((fence_start, i));
                    fence = None;
                } else {
                    let line_end = input[content_pos..]
                        .find('\n')
                        .map_or(bytes.len(), |r| content_pos + r + 1);
                    if is_closing_fence(input, content_pos, f) {
                        ranges.push((fence_start, line_end));
                        fence = None;
                    }
                    i = line_end;
                    at_line_start = true;
                    continue;
                }
            }
            if let Some((new_fence, _)) = try_open_fence(input, content_pos, qdepth) {
                let line_end = input[content_pos..]
                    .find('\n')
                    .map_or(bytes.len(), |r| content_pos + r + 1);
                fence = Some((new_fence, i));
                i = line_end;
                at_line_start = true;
                continue;
            }
            i = content_pos;
            at_line_start = false;
            if i >= bytes.len() {
                break;
            }
        }

        if bytes[i] == b'\n' {
            i += 1;
            at_line_start = true;
            continue;
        }
        if bytes[i] == b'\\' && i + 1 < bytes.len() && matches!(bytes[i + 1], b'\\' | b'`') {
            i += 2;
            continue;
        }
        if bytes[i] == b'`' {
            if let Some(end) = find_inline_code_end(input, i) {
                ranges.push((i, end));
                i = end;
                continue;
            }
            let ticks = bytes[i..].iter().take_while(|&&b| b == b'`').count();
            i += ticks;
            continue;
        }
        i += 1;
    }

    if let Some((_, fence_start)) = fence {
        ranges.push((fence_start, bytes.len()));
    }
    ranges
}

fn is_offset_in_ranges(ranges: &[(usize, usize)], pos: usize) -> bool {
    let idx = ranges.partition_point(|&(start, _)| start <= pos);
    idx > 0 && pos < ranges[idx - 1].1
}

fn find_html_tag_end(s: &str, start: usize) -> Option<usize> {
    let bytes = s.as_bytes();
    if bytes.get(start) != Some(&b'<') {
        return None;
    }
    let limit = (start + MAX_HTML_TAG_LEN).min(bytes.len());
    let mut i = start + 1;
    let mut quote: Option<u8> = None;
    let mut last_non_ws: u8 = 0;
    while i < limit {
        let b = bytes[i];
        if let Some(q) = quote {
            if b == q {
                quote = None;
                last_non_ws = b;
            }
        } else {
            match b {
                b'>' => return Some(i),
                b'<' => return None,
                b'"' | b'\'' if last_non_ws == b'=' => {
                    quote = Some(b);
                }
                _ => {
                    if !b.is_ascii_whitespace() {
                        last_non_ws = b;
                    }
                }
            }
        }
        i += 1;
    }
    None
}

fn is_html_tag_inner(inner: &str) -> bool {
    let bytes = inner.as_bytes();
    if bytes.is_empty() {
        return false;
    }
    if bytes[0] == b'/' {
        let rest = &bytes[1..];
        if !rest.first().is_some_and(u8::is_ascii_alphabetic) {
            return false;
        }
        let name_len = rest
            .iter()
            .take_while(|b| b.is_ascii_alphanumeric() || **b == b'-')
            .count();
        return rest[name_len..].iter().all(u8::is_ascii_whitespace);
    }
    if !bytes[0].is_ascii_alphabetic() {
        return false;
    }
    let name_len = bytes
        .iter()
        .take_while(|b| b.is_ascii_alphanumeric() || **b == b'-')
        .count();
    let rest = &bytes[name_len..];
    if rest.is_empty() {
        return true;
    }
    if rest[0] == b'/' {
        return rest[1..].iter().all(u8::is_ascii_whitespace);
    }
    if !rest[0].is_ascii_whitespace() {
        return false;
    }
    let mut i = 0usize;
    while i < rest.len() {
        while i < rest.len() && rest[i].is_ascii_whitespace() {
            i += 1;
        }
        if i >= rest.len() {
            return true;
        }
        if rest[i] == b'/' {
            return rest[i + 1..].iter().all(u8::is_ascii_whitespace);
        }
        if !(rest[i].is_ascii_alphabetic() || rest[i] == b'_' || rest[i] == b':') {
            return false;
        }
        while i < rest.len()
            && !rest[i].is_ascii_whitespace()
            && !matches!(rest[i], b'=' | b'/')
        {
            if matches!(
                rest[i],
                b'&' | b'|' | b'(' | b')' | b';' | b'+' | b'*' | b',' | b'<'
            ) {
                return false;
            }
            i += 1;
        }
        while i < rest.len() && rest[i].is_ascii_whitespace() {
            i += 1;
        }
        if i < rest.len() && rest[i] == b'=' {
            i += 1;
            while i < rest.len() && rest[i].is_ascii_whitespace() {
                i += 1;
            }
            if i >= rest.len() {
                return false;
            }
            if rest[i] == b'"' || rest[i] == b'\'' {
                let q = rest[i];
                i += 1;
                while i < rest.len() && rest[i] != q {
                    i += 1;
                }
                if i >= rest.len() {
                    return false;
                }
                i += 1;
            } else {
                while i < rest.len() && !rest[i].is_ascii_whitespace() {
                    i += 1;
                }
            }
        }
    }
    true
}

fn is_self_closing_tag(inner: &str) -> bool {
    !inner.starts_with('/') && inner.trim_end().ends_with('/')
}

fn collapse_tag_to_single_line(inner: &str) -> String {
    let mut out = String::with_capacity(inner.len());
    let mut quote: Option<char> = None;
    let mut prev_ws = false;
    for ch in inner.trim().chars() {
        if let Some(q) = quote {
            if ch == q {
                quote = None;
                out.push(ch);
            } else if ch == '\n' || ch == '\r' {
                out.push(' ');
            } else {
                out.push(ch);
            }
            prev_ws = false;
        } else if ch == '"' || ch == '\'' {
            quote = Some(ch);
            out.push(ch);
            prev_ws = false;
        } else if ch.is_whitespace() {
            if !prev_ws {
                out.push(' ');
                prev_ws = true;
            }
        } else {
            out.push(ch);
            prev_ws = false;
        }
    }
    out
}

fn try_match_ignored_block(lower: &str, original: &str, start: usize) -> Option<usize> {
    let rest_lower = &lower[start..];
    let tag = if rest_lower.starts_with("<style") {
        "style"
    } else if rest_lower.starts_with("<script") {
        "script"
    } else {
        return None;
    };
    let after_name = start + 1 + tag.len();
    let next_b = lower.as_bytes().get(after_name).copied();
    if !matches!(next_b, Some(b'>' | b' ' | b'\t' | b'\n' | b'/')) {
        return None;
    }
    let open_gt = find_html_tag_end(original, start)?;
    let inner = &original[start + 1..open_gt];
    if !is_html_tag_inner(inner) {
        return None;
    }
    if is_self_closing_tag(inner) {
        return Some(open_gt + 1);
    }
    let close_pat = format!("</{tag}");
    let mut search = open_gt + 1;
    while let Some(rel) = lower[search..].find(&close_pat) {
        let close_start = search + rel;
        let after_close = close_start + close_pat.len();
        let tail = &lower.as_bytes()[after_close..];
        let ws_len = tail.iter().take_while(|b| b.is_ascii_whitespace()).count();
        if tail.get(ws_len) == Some(&b'>') {
            return Some(after_close + ws_len + 1);
        }
        search = after_close;
    }
    None
}

fn strip_comments_and_ignored_blocks(input: &str) -> String {
    let s = input.replace("\r\n", "\n").replace('\r', "\n");
    let lower = s.to_ascii_lowercase();
    let bytes = s.as_bytes();
    let mut out = String::with_capacity(s.len());
    let mut i = 0usize;
    let mut at_line_start = true;
    let mut fence: Option<FenceState> = None;

    while i < bytes.len() {
        if at_line_start {
            let (content_pos, qdepth) = parse_line_prefix(&s, i);
            if let Some(f) = fence {
                if qdepth < f.quote_depth {
                    fence = None;
                } else {
                    let line_end = s[content_pos..]
                        .find('\n')
                        .map_or(bytes.len(), |r| content_pos + r + 1);
                    if is_closing_fence(&s, content_pos, f) {
                        fence = None;
                    }
                    out.push_str(&s[i..line_end]);
                    i = line_end;
                    at_line_start = true;
                    continue;
                }
            }
            if let Some((new_fence, _)) = try_open_fence(&s, content_pos, qdepth) {
                let line_end = s[content_pos..]
                    .find('\n')
                    .map_or(bytes.len(), |r| content_pos + r + 1);
                fence = Some(new_fence);
                out.push_str(&s[i..line_end]);
                i = line_end;
                at_line_start = true;
                continue;
            }
            out.push_str(&s[i..content_pos]);
            i = content_pos;
            at_line_start = false;
            if i >= bytes.len() {
                break;
            }
        }

        if bytes[i] == b'\n' {
            out.push('\n');
            i += 1;
            at_line_start = true;
            continue;
        }

        if bytes[i] == b'\\'
            && i + 1 < bytes.len()
            && matches!(bytes[i + 1], b'\\' | b'`' | b'<')
        {
            out.push_str(&s[i..i + 2]);
            i += 2;
            continue;
        }

        if bytes[i] == b'`' {
            if let Some(end) = find_inline_code_end(&s, i) {
                out.push_str(&s[i..end]);
                i = end;
                continue;
            }
            let ticks = bytes[i..].iter().take_while(|&&b| b == b'`').count();
            out.push_str(&s[i..i + ticks]);
            i += ticks;
            continue;
        }

        if s[i..].starts_with("<!--") {
            if let Some(rel_end) = s[i + 4..].find("-->") {
                i = i + 4 + rel_end + 3;
                if out.is_empty() || out.ends_with('\n') {
                    at_line_start = true;
                }
                continue;
            }
            out.push_str("<!--");
            i += 4;
            continue;
        }

        if bytes[i] == b'<'
            && let Some(skip_end) = try_match_ignored_block(&lower, &s, i)
        {
            i = skip_end;
            if out.is_empty() || out.ends_with('\n') {
                at_line_start = true;
            }
            continue;
        }

        let Some(ch) = s[i..].chars().next() else {
            break;
        };
        out.push(ch);
        i += ch.len_utf8();
    }

    out
}

fn parse_blocks(input: &str, details_counter: &mut usize) -> Vec<MdBlock> {
    let mut blocks = Vec::new();
    let mut cursor = 0usize;

    while cursor < input.len() {
        let rest = &input[cursor..];
        let lower = rest.to_ascii_lowercase();

        let next_details = find_html_block(&lower, rest, "details");
        let next_table = find_html_block(&lower, rest, "table");
        let next_pre = find_html_block(&lower, rest, "pre");

        let earliest = [
            next_details.map(|r| (r.0, r.1, "details")),
            next_table.map(|r| (r.0, r.1, "table")),
            next_pre.map(|r| (r.0, r.1, "pre")),
        ]
        .into_iter()
        .flatten()
        .min_by_key(|(start, _, _)| *start);

        if let Some((start, end, kind)) = earliest {
            if start > 0 {
                parse_markdown_lines(&rest[..start], details_counter, &mut blocks);
            }
            let chunk = &rest[start..end];
            match kind {
                "details" => {
                    if let Some(det) = parse_html_details(chunk, details_counter) {
                        blocks.push(det);
                    }
                }
                "table" => {
                    if let Some(tbl) = parse_html_table(chunk) {
                        blocks.push(tbl);
                    }
                }
                "pre" => {
                    let inner = strip_outer_tag(chunk);
                    let code_inner = if inner.trim_start().to_ascii_lowercase().starts_with("<code") {
                        strip_outer_tag(inner.trim())
                    } else {
                        inner
                    };
                    let decoded = decode_html_entities(&strip_all_html_tags(code_inner));
                    if !decoded.trim().is_empty() {
                        blocks.push(MdBlock::CodeBlock {
                            lang: None,
                            code: decoded.trim_matches('\n').to_string(),
                        });
                    }
                }
                _ => {}
            }
            cursor += end;
        } else {
            parse_markdown_lines(rest, details_counter, &mut blocks);
            break;
        }
    }

    merge_adjacent_badge_rows(blocks)
}

fn find_html_block(lower: &str, original: &str, tag: &str) -> Option<(usize, usize)> {
    let open_pat = format!("<{tag}");
    let close_pat = format!("</{tag}");
    let mut search_from = 0usize;
    let mut code_ranges: Option<Vec<(usize, usize)>> = None;

    while let Some(rel) = lower[search_from..].find(&open_pat) {
        let pos = search_from + rel;
        let ranges = code_ranges.get_or_insert_with(|| compute_code_ranges(original));
        if is_offset_in_ranges(ranges, pos) {
            search_from = pos + open_pat.len();
            continue;
        }
        let after_tag = lower.as_bytes().get(pos + open_pat.len()).copied();
        if !matches!(after_tag, Some(b'>' | b' ' | b'\t' | b'\n' | b'/')) {
            search_from = pos + open_pat.len();
            continue;
        }
        let Some(open_gt) = find_html_tag_end(original, pos) else {
            search_from = pos + open_pat.len();
            continue;
        };
        let open_inner = &original[pos + 1..open_gt];
        if !is_html_tag_inner(open_inner) {
            search_from = pos + open_pat.len();
            continue;
        }
        if is_self_closing_tag(open_inner) {
            search_from = open_gt + 1;
            continue;
        }
        if !lower[open_gt + 1..].contains(&close_pat) {
            return None;
        }

        let skip_inner_code = tag != "pre";
        let mut depth = 1usize;
        let mut scan = open_gt + 1;
        while scan < lower.len() {
            let next_open = lower[scan..].find(&open_pat).map(|i| scan + i);
            let next_close = lower[scan..].find(&close_pat).map(|i| scan + i);
            match (next_open, next_close) {
                (Some(o), Some(c)) if o < c => {
                    if skip_inner_code && is_offset_in_ranges(ranges, o) {
                        scan = o + open_pat.len();
                        continue;
                    }
                    let b = lower.as_bytes().get(o + open_pat.len()).copied();
                    if matches!(b, Some(b'>' | b' ' | b'\t' | b'\n' | b'/'))
                        && let Some(nested_gt) = find_html_tag_end(original, o)
                        && is_html_tag_inner(&original[o + 1..nested_gt])
                    {
                        if !is_self_closing_tag(&original[o + 1..nested_gt]) {
                            depth += 1;
                        }
                        scan = nested_gt + 1;
                    } else {
                        scan = o + open_pat.len();
                    }
                }
                (_, Some(c)) => {
                    if skip_inner_code && is_offset_in_ranges(ranges, c) {
                        scan = c + close_pat.len();
                        continue;
                    }
                    let after_close = c + close_pat.len();
                    let tail = &lower.as_bytes()[after_close..];
                    let ws_len = tail.iter().take_while(|b| b.is_ascii_whitespace()).count();
                    if tail.get(ws_len) == Some(&b'>') {
                        depth = depth.saturating_sub(1);
                        let end = after_close + ws_len + 1;
                        if depth == 0 {
                            return Some((pos, end));
                        }
                        scan = end;
                    } else {
                        scan = after_close;
                    }
                }
                _ => break,
            }
        }
        search_from = open_gt + 1;
    }
    None
}

fn strip_outer_tag(chunk: &str) -> &str {
    let Some(open_end) = find_html_tag_end(chunk, 0).or_else(|| chunk.find('>')) else {
        return chunk;
    };
    let Some(close_start) = chunk.rfind("</") else {
        return &chunk[open_end + 1..];
    };
    if close_start > open_end {
        &chunk[open_end + 1..close_start]
    } else {
        ""
    }
}

fn parse_html_details(chunk: &str, details_counter: &mut usize) -> Option<MdBlock> {
    let inner = strip_outer_tag(chunk);
    let lower = inner.to_ascii_lowercase();
    let (summary, body) = if let Some((s_start, s_end)) = find_html_block(&lower, inner, "summary") {
        let sum_raw = strip_outer_tag(&inner[s_start..s_end]);
        let sum_clean = decode_html_entities(&strip_all_html_tags(sum_raw))
            .trim()
            .to_string();
        let rest = format!("{}\n{}", &inner[..s_start], &inner[s_end..]);
        (sum_clean, rest)
    } else {
        (String::new(), inner.to_string())
    };
    let id = *details_counter;
    *details_counter += 1;
    let blocks = parse_blocks(&body, details_counter);
    if summary.is_empty() && blocks.is_empty() {
        return None;
    }
    Some(MdBlock::Details {
        id,
        summary: if summary.is_empty() {
            "Details".to_string()
        } else {
            summary
        },
        blocks,
    })
}

fn find_next_html_tag(
    lower: &str,
    original: &str,
    from: usize,
    tags: &[&str],
) -> Option<(usize, usize, bool)> {
    let mut best: Option<(usize, usize, bool)> = None;
    for &tag in tags {
        let open_pat = format!("<{tag}");
        let mut search = from;
        while let Some(rel) = lower[search..].find(&open_pat) {
            let pos = search + rel;
            if best.is_some_and(|(b_pos, _, _)| pos >= b_pos) {
                break;
            }
            let after = lower.as_bytes().get(pos + open_pat.len()).copied();
            if matches!(after, Some(b'>' | b' ' | b'\t' | b'\n' | b'/'))
                && let Some(gt) = find_html_tag_end(original, pos)
                && is_html_tag_inner(&original[pos + 1..gt])
            {
                let self_closing = is_self_closing_tag(&original[pos + 1..gt]);
                best = Some((pos, gt + 1, self_closing));
                break;
            }
            search = pos + open_pat.len();
        }
    }
    best
}

fn find_next_closing_tag(lower: &str, from: usize, tags: &[&str]) -> Option<(usize, usize)> {
    let mut best: Option<(usize, usize)> = None;
    for &tag in tags {
        let close_pat = format!("</{tag}");
        let mut search = from;
        while let Some(rel) = lower[search..].find(&close_pat) {
            let pos = search + rel;
            if best.is_some_and(|(b_pos, _)| pos >= b_pos) {
                break;
            }
            let after = pos + close_pat.len();
            let tail = &lower.as_bytes()[after..];
            let ws = tail.iter().take_while(|b| b.is_ascii_whitespace()).count();
            if tail.get(ws) == Some(&b'>') {
                best = Some((pos, after + ws + 1));
                break;
            }
            search = after;
        }
    }
    best
}

fn find_table_elem_end(
    lower: &str,
    original: &str,
    from: usize,
    implicit_open_stops: &[&str],
    close_stops: &[&str],
) -> (usize, usize) {
    let mut scan = from;
    let mut nested_table_depth = 0usize;
    while scan < lower.len() {
        let next_tbl_open = find_next_html_tag(lower, original, scan, &["table"]);
        let next_tbl_close = find_next_closing_tag(lower, scan, &["table"]);
        if nested_table_depth > 0 {
            match (next_tbl_open, next_tbl_close) {
                (Some((to, to_end, sc)), Some((tc, _))) if to < tc => {
                    if !sc {
                        nested_table_depth += 1;
                    }
                    scan = to_end;
                }
                (_, Some((_, tc_end))) => {
                    nested_table_depth -= 1;
                    scan = tc_end;
                }
                _ => return (lower.len(), lower.len()),
            }
            continue;
        }

        let next_open_stop = find_next_html_tag(lower, original, scan, implicit_open_stops);
        let next_close_stop = find_next_closing_tag(lower, scan, close_stops);

        let tbl_pos = next_tbl_open.map_or(usize::MAX, |(p, _, _)| p);
        let open_pos = next_open_stop.map_or(usize::MAX, |(p, _, _)| p);
        let close_pos = next_close_stop.map_or(usize::MAX, |(p, _)| p);

        if let Some((_, to_end, sc)) = next_tbl_open
            && tbl_pos < open_pos
            && tbl_pos < close_pos
        {
            if !sc {
                nested_table_depth += 1;
            }
            scan = to_end;
        } else if let Some((cp, c_end)) = next_close_stop
            && close_pos <= open_pos
        {
            return (cp, c_end);
        } else if open_pos < usize::MAX {
            return (open_pos, open_pos);
        } else {
            return (lower.len(), lower.len());
        }
    }
    (lower.len(), lower.len())
}

fn parse_html_table(chunk: &str) -> Option<MdBlock> {
    let table_inner = strip_outer_tag(chunk);
    let lower = table_inner.to_ascii_lowercase();
    let mut headers: Vec<Vec<InlineSpan>> = Vec::new();
    let mut rows: Vec<Vec<Vec<InlineSpan>>> = Vec::new();
    let mut cursor = 0usize;

    while let Some((_, tr_open_end, tr_self_closing)) =
        find_next_html_tag(&lower, table_inner, cursor, &["tr"])
    {
        if tr_self_closing {
            cursor = tr_open_end;
            continue;
        }
        let (tr_content_end, next_cursor) = find_table_elem_end(
            &lower,
            table_inner,
            tr_open_end,
            &["tr"],
            &["tr", "thead", "tbody", "tfoot", "table"],
        );
        let tr_inner = &table_inner[tr_open_end..tr_content_end];
        let tr_lower = &lower[tr_open_end..tr_content_end];
        let mut cells = Vec::new();
        let mut cell_cursor = 0usize;

        while let Some((_, c_open_end, c_self_closing)) =
            find_next_html_tag(tr_lower, tr_inner, cell_cursor, &["th", "td"])
        {
            if c_self_closing {
                cells.push(Vec::new());
                cell_cursor = c_open_end;
                continue;
            }
            let (c_content_end, next_cell_cursor) = find_table_elem_end(
                tr_lower,
                tr_inner,
                c_open_end,
                &["th", "td"],
                &["th", "td"],
            );
            let cell_inner = tr_inner[c_open_end..c_content_end].trim();
            cells.push(parse_inline_spans(cell_inner));
            cell_cursor = next_cell_cursor;
        }

        if !cells.is_empty() {
            if headers.is_empty() {
                headers = cells;
            } else {
                rows.push(cells);
            }
        }
        cursor = next_cursor;
    }

    if headers.is_empty() && rows.is_empty() {
        return None;
    }
    Some(MdBlock::Table { headers, rows })
}

fn push_bq_newline(out: &mut String, blockquote_depth: usize) {
    out.push('\n');
    for _ in 0..blockquote_depth {
        out.push_str("> ");
    }
}

fn is_at_fresh_line(out: &str, blockquote_depth: usize) -> bool {
    if out.is_empty() {
        return true;
    }
    if blockquote_depth == 0 {
        return out.ends_with('\n');
    }
    let suffix = "> ".repeat(blockquote_depth);
    out == suffix || out.ends_with(&format!("\n{suffix}"))
}

fn ensure_fresh_line(out: &mut String, blockquote_depth: usize) {
    if !is_at_fresh_line(out, blockquote_depth) {
        push_bq_newline(out, blockquote_depth);
    }
}

fn push_sentinel(out: &mut String, sentinel: &str, blockquote_depth: usize) {
    ensure_fresh_line(out, blockquote_depth);
    out.push_str(sentinel);
    push_bq_newline(out, blockquote_depth);
}

fn try_collapse_html_linked_images(
    input: &str,
    after_open_a: usize,
    collapsed_open_a: &str,
) -> Option<(String, usize)> {
    let mut pos = after_open_a;
    let mut imgs: Vec<String> = Vec::new();

    while pos < input.len() {
        let rest = &input[pos..];
        let trimmed = skip_media_separators(rest);
        pos = input.len() - trimmed.len();
        if pos >= input.len() {
            return None;
        }
        if input.as_bytes()[pos] != b'<' {
            return None;
        }
        let gt = find_html_tag_end(input, pos)?;
        let inner = &input[pos + 1..gt];
        if !is_html_tag_inner(inner) {
            return None;
        }
        let lower = inner.to_ascii_lowercase();
        let is_closing = lower.starts_with('/');
        let tag_name = lower
            .trim_start_matches('/')
            .split(|ch: char| ch.is_whitespace() || ch == '/')
            .next()
            .unwrap_or("");

        if is_closing && tag_name == "a" {
            if imgs.is_empty() {
                return None;
            }
            let mut out = String::new();
            for (idx, img) in imgs.iter().enumerate() {
                if idx > 0 {
                    out.push(' ');
                }
                out.push('<');
                out.push_str(collapsed_open_a);
                out.push_str("><");
                out.push_str(img);
                out.push_str("></a>");
            }
            return Some((out, gt + 1));
        }
        if !is_closing && tag_name == "img" {
            imgs.push(collapse_tag_to_single_line(inner));
            pos = gt + 1;
            continue;
        }
        if is_closing && tag_name == "img" {
            pos = gt + 1;
            continue;
        }
        return None;
    }

    None
}

fn normalize_inline_block_html(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = String::with_capacity(input.len() + 64);
    let mut i = 0usize;
    let mut at_line_start = true;
    let mut fence: Option<FenceState> = None;
    let mut blockquote_depth = 0usize;
    let mut align_stack: Vec<(&'static str, bool)> = Vec::new();
    let mut list_stack: Vec<bool> = Vec::new();
    let mut in_heading = false;
    let mut in_li = false;
    let mut suppress_leading_ws = false;

    while i < bytes.len() {
        if fence.is_none() && suppress_leading_ws && bytes[i].is_ascii_whitespace() {
            i += 1;
            continue;
        }

        if at_line_start {
            let (content_pos, qdepth) = parse_line_prefix(input, i);
            if let Some(f) = fence {
                if qdepth < f.quote_depth {
                    fence = None;
                } else {
                    let line_end = input[content_pos..]
                        .find('\n')
                        .map_or(bytes.len(), |r| content_pos + r);
                    if is_closing_fence(input, content_pos, f) {
                        fence = None;
                    }
                    out.push_str(&input[i..line_end]);
                    if line_end < bytes.len() {
                        push_bq_newline(&mut out, blockquote_depth);
                        i = line_end + 1;
                    } else {
                        i = line_end;
                    }
                    at_line_start = true;
                    continue;
                }
            }
            if let Some((new_fence, _)) = try_open_fence(input, content_pos, qdepth) {
                let line_end = input[content_pos..]
                    .find('\n')
                    .map_or(bytes.len(), |r| content_pos + r);
                fence = Some(new_fence);
                suppress_leading_ws = false;
                out.push_str(&input[i..line_end]);
                if line_end < bytes.len() {
                    push_bq_newline(&mut out, blockquote_depth);
                    i = line_end + 1;
                } else {
                    i = line_end;
                }
                at_line_start = true;
                continue;
            }
            out.push_str(&input[i..content_pos]);
            i = content_pos;
            at_line_start = false;
            if i >= bytes.len() {
                break;
            }
        }

        if bytes[i] == b'\n' {
            if in_heading || in_li {
                let mut j = i + 1;
                while j < bytes.len() && (bytes[j] == b' ' || bytes[j] == b'\t') {
                    j += 1;
                }
                if j < bytes.len() && bytes[j] == b'\n' {
                    in_heading = false;
                    in_li = false;
                    suppress_leading_ws = false;
                    push_bq_newline(&mut out, blockquote_depth);
                    at_line_start = true;
                } else {
                    if !out.ends_with(' ') {
                        out.push(' ');
                    }
                    suppress_leading_ws = true;
                }
            } else {
                push_bq_newline(&mut out, blockquote_depth);
                at_line_start = true;
            }
            i += 1;
            continue;
        }

        if bytes[i] == b'\\'
            && i + 1 < bytes.len()
            && matches!(bytes[i + 1], b'\\' | b'`' | b'<')
        {
            suppress_leading_ws = false;
            out.push_str(&input[i..i + 2]);
            i += 2;
            continue;
        }

        if bytes[i] == b'`' {
            suppress_leading_ws = false;
            if let Some(end) = find_inline_code_end(input, i) {
                out.push_str(&input[i..end]);
                i = end;
                continue;
            }
            let ticks = bytes[i..].iter().take_while(|&&b| b == b'`').count();
            out.push_str(&input[i..i + ticks]);
            i += ticks;
            continue;
        }

        if bytes[i] == b'<'
            && !out.ends_with("](")
            && let Some(open_gt) = find_html_tag_end(input, i)
            && is_html_tag_inner(&input[i + 1..open_gt])
        {
            let inner = &input[i + 1..open_gt];
            let lower = inner.to_ascii_lowercase();
            let is_closing = lower.starts_with('/');
            let is_self_closing = is_self_closing_tag(inner);
            let tag_name = lower
                .trim_start_matches('/')
                .split(|ch: char| ch.is_whitespace() || ch == '/')
                .next()
                .unwrap_or("");
            let next_i = open_gt + 1;

            match tag_name {
                "br" => {
                    if in_heading || in_li {
                        if !suppress_leading_ws && !out.ends_with(' ') {
                            out.push(' ');
                        }
                    } else {
                        push_bq_newline(&mut out, blockquote_depth);
                        at_line_start = true;
                    }
                }
                "hr" => {
                    in_heading = false;
                    in_li = false;
                    suppress_leading_ws = false;
                    push_bq_newline(&mut out, blockquote_depth);
                    out.push_str("---");
                    push_bq_newline(&mut out, blockquote_depth);
                    at_line_start = true;
                }
                "h1" | "h2" | "h3" | "h4" | "h5" | "h6" => {
                    if !is_closing {
                        if !is_self_closing {
                            in_li = false;
                            push_bq_newline(&mut out, blockquote_depth);
                            match tag_name {
                                "h1" => out.push_str("# "),
                                "h2" => out.push_str("## "),
                                "h3" => out.push_str("### "),
                                _ => out.push_str("#### "),
                            }
                            in_heading = true;
                            suppress_leading_ws = true;
                            at_line_start = false;
                        }
                    } else {
                        in_heading = false;
                        suppress_leading_ws = false;
                        push_bq_newline(&mut out, blockquote_depth);
                        push_bq_newline(&mut out, blockquote_depth);
                        at_line_start = true;
                    }
                }
                "center" => {
                    if !is_closing {
                        if !is_self_closing {
                            let emit_center = !in_heading && !in_li;
                            align_stack.push(("center", emit_center));
                            if emit_center {
                                push_sentinel(&mut out, SENTINEL_CENTER_ON, blockquote_depth);
                                at_line_start = true;
                            }
                        }
                    } else if let Some(pos) =
                        align_stack.iter().rposition(|&(t, _)| t == "center")
                    {
                        let centered_closes = align_stack
                            .drain(pos..)
                            .filter(|&(_, centered)| centered)
                            .count();
                        if centered_closes > 0 {
                            for _ in 0..centered_closes {
                                push_sentinel(&mut out, SENTINEL_CENTER_OFF, blockquote_depth);
                            }
                            at_line_start = true;
                        } else if !in_heading && !in_li {
                            push_bq_newline(&mut out, blockquote_depth);
                            push_bq_newline(&mut out, blockquote_depth);
                            at_line_start = true;
                        }
                    }
                }
                "p" | "div" | "section" | "article" | "header" | "footer" => {
                    let canonical = match tag_name {
                        "p" => "p",
                        "div" => "div",
                        "section" => "section",
                        "article" => "article",
                        "header" => "header",
                        _ => "footer",
                    };
                    if !is_closing {
                        if is_self_closing {
                            if !in_heading && !in_li && !suppress_leading_ws {
                                push_bq_newline(&mut out, blockquote_depth);
                                push_bq_newline(&mut out, blockquote_depth);
                                at_line_start = true;
                            }
                        } else {
                            if canonical == "p"
                                && align_stack.last().is_some_and(|&(t, _)| t == "p")
                                && let Some((_, true)) = align_stack.pop()
                            {
                                push_sentinel(&mut out, SENTINEL_CENTER_OFF, blockquote_depth);
                            }
                            let is_centered = extract_html_attr(inner, "align")
                                .is_some_and(|a| a.eq_ignore_ascii_case("center"));
                            let emit_center = is_centered && !in_heading && !in_li;
                            align_stack.push((canonical, emit_center));
                            if emit_center {
                                push_sentinel(&mut out, SENTINEL_CENTER_ON, blockquote_depth);
                                at_line_start = true;
                            } else if in_heading || in_li {
                                if !suppress_leading_ws && !out.ends_with(' ') {
                                    out.push(' ');
                                }
                            } else if !suppress_leading_ws {
                                push_bq_newline(&mut out, blockquote_depth);
                                push_bq_newline(&mut out, blockquote_depth);
                                at_line_start = true;
                            } else {
                                at_line_start = true;
                            }
                        }
                    } else {
                        let centered_closes = if let Some(pos) =
                            align_stack.iter().rposition(|&(t, _)| t == canonical)
                        {
                            align_stack
                                .drain(pos..)
                                .filter(|&(_, centered)| centered)
                                .count()
                        } else {
                            0
                        };
                        if centered_closes > 0 {
                            for _ in 0..centered_closes {
                                push_sentinel(&mut out, SENTINEL_CENTER_OFF, blockquote_depth);
                            }
                            at_line_start = true;
                        } else if in_heading || in_li {
                            if !suppress_leading_ws && !out.ends_with(' ') {
                                out.push(' ');
                            }
                        } else if !suppress_leading_ws {
                            push_bq_newline(&mut out, blockquote_depth);
                            push_bq_newline(&mut out, blockquote_depth);
                            at_line_start = true;
                        }
                    }
                }
                "ul" | "ol" => {
                    if !is_closing {
                        if !is_self_closing {
                            list_stack.push(tag_name == "ol");
                            in_li = false;
                            in_heading = false;
                            ensure_fresh_line(&mut out, blockquote_depth);
                            suppress_leading_ws = true;
                            at_line_start = true;
                        }
                    } else {
                        list_stack.pop();
                        in_li = false;
                        ensure_fresh_line(&mut out, blockquote_depth);
                        suppress_leading_ws = !list_stack.is_empty();
                        at_line_start = true;
                    }
                }
                "li" => {
                    if !is_closing {
                        if !is_self_closing {
                            in_heading = false;
                            ensure_fresh_line(&mut out, blockquote_depth);
                            let indent_spaces = list_stack.len().saturating_sub(1).min(4) * 2;
                            for _ in 0..indent_spaces {
                                out.push(' ');
                            }
                            if list_stack.last().copied().unwrap_or(false) {
                                out.push_str("1. ");
                            } else {
                                out.push_str("- ");
                            }
                            in_li = true;
                            suppress_leading_ws = true;
                            at_line_start = false;
                        }
                    } else {
                        in_li = false;
                        ensure_fresh_line(&mut out, blockquote_depth);
                        suppress_leading_ws = !list_stack.is_empty();
                        at_line_start = true;
                    }
                }
                "blockquote" => {
                    if !is_closing {
                        if !is_self_closing {
                            in_heading = false;
                            in_li = false;
                            blockquote_depth += 1;
                            push_bq_newline(&mut out, blockquote_depth);
                            suppress_leading_ws = true;
                            at_line_start = true;
                        }
                    } else {
                        in_heading = false;
                        in_li = false;
                        suppress_leading_ws = false;
                        blockquote_depth = blockquote_depth.saturating_sub(1);
                        if blockquote_depth == 0 {
                            out.push_str("\n\n");
                        } else {
                            push_bq_newline(&mut out, blockquote_depth);
                        }
                        at_line_start = true;
                    }
                }
                "img" if is_closing => {}
                "a" if !is_closing && !is_self_closing => {
                    suppress_leading_ws = false;
                    let collapsed = collapse_tag_to_single_line(inner);
                    if let Some((linked_imgs, after_close_a)) =
                        try_collapse_html_linked_images(input, next_i, &collapsed)
                    {
                        out.push_str(&linked_imgs);
                        i = after_close_a;
                        at_line_start = false;
                        continue;
                    }
                    out.push('<');
                    out.push_str(&collapsed);
                    out.push('>');
                    at_line_start = false;
                }
                "a" | "img" | "b" | "strong" | "i" | "em" | "code" | "s" | "del" | "strike"
                | "kbd" | "sub" | "sup" | "mark" => {
                    suppress_leading_ws = false;
                    out.push('<');
                    out.push_str(&collapse_tag_to_single_line(inner));
                    out.push('>');
                    at_line_start = false;
                }
                _ => {}
            }
            i = next_i;
            continue;
        }

        let Some(ch) = input[i..].chars().next() else {
            break;
        };
        if !ch.is_whitespace() {
            suppress_leading_ws = false;
        }
        out.push(ch);
        i += ch.len_utf8();
    }

    out
}

fn parse_markdown_lines(input: &str, details_counter: &mut usize, out: &mut Vec<MdBlock>) {
    let normalized = normalize_inline_block_html(input);
    let lines: Vec<&str> = normalized.lines().collect();
    let mut i = 0usize;
    let mut center_depth = 0usize;

    while i < lines.len() {
        let raw_line = lines[i];
        let trimmed = raw_line.trim();

        if trimmed.is_empty() {
            i += 1;
            continue;
        }
        if trimmed == SENTINEL_CENTER_ON {
            center_depth += 1;
            i += 1;
            continue;
        }
        if trimmed == SENTINEL_CENTER_OFF {
            center_depth = center_depth.saturating_sub(1);
            i += 1;
            continue;
        }

        if let Some((fence_state, after_fence)) = try_open_fence(trimmed, 0, 0) {
            let lang_str = trimmed[after_fence..].trim();
            let lang = (!lang_str.is_empty()).then(|| lang_str.to_string());
            let mut code_lines = Vec::new();
            i += 1;
            while i < lines.len() {
                let lt = lines[i].trim_start();
                if is_closing_fence(lt, 0, fence_state) {
                    i += 1;
                    break;
                }
                code_lines.push(lines[i]);
                i += 1;
            }
            out.push(MdBlock::CodeBlock {
                lang,
                code: code_lines.join("\n"),
            });
            continue;
        }

        let centered = center_depth > 0;
        let line_content = trimmed;

        if is_horizontal_rule(line_content) {
            out.push(MdBlock::Divider);
            i += 1;
            continue;
        }

        if let Some((level, heading_text)) = parse_atx_heading(line_content) {
            let spans = parse_inline_spans(heading_text);
            if !spans.is_empty() {
                out.push(MdBlock::Heading { level, spans });
            }
            i += 1;
            continue;
        }

        if let Some(mut raw_items) = parse_media_only_items(line_content) {
            i += 1;
            while i < lines.len() {
                let nt = lines[i].trim();
                if nt.is_empty()
                    || nt == SENTINEL_CENTER_ON
                    || nt == SENTINEL_CENTER_OFF
                {
                    break;
                }
                if let Some(more) = parse_media_only_items(nt) {
                    raw_items.extend(more);
                    i += 1;
                } else {
                    break;
                }
            }
            push_media_items(raw_items, centered, out);
            continue;
        }

        if i + 1 < lines.len()
            && line_content.contains('|')
            && is_gfm_table_separator(lines[i + 1].trim())
        {
            let headers = split_gfm_table_row(line_content)
                .into_iter()
                .map(|c| parse_inline_spans(&c))
                .collect::<Vec<_>>();
            i += 2;
            let mut rows = Vec::new();
            while i < lines.len() {
                let r = lines[i].trim();
                if r.is_empty() || !r.contains('|') {
                    break;
                }
                rows.push(
                    split_gfm_table_row(r)
                        .into_iter()
                        .map(|c| parse_inline_spans(&c))
                        .collect(),
                );
                i += 1;
            }
            out.push(MdBlock::Table { headers, rows });
            continue;
        }

        if line_content.starts_with('>') {
            let mut quote_lines = Vec::new();
            while i < lines.len() {
                let lt = lines[i].trim();
                if let Some(rest) = lt.strip_prefix('>') {
                    quote_lines.push(rest.strip_prefix(' ').unwrap_or(rest));
                    i += 1;
                } else {
                    break;
                }
            }
            while quote_lines.first().is_some_and(|l| l.trim().is_empty()) {
                quote_lines.remove(0);
            }
            let mut callout = None;
            if let Some(first) = quote_lines.first().copied() {
                let f = first.trim();
                let kind = match f.to_ascii_uppercase().as_str() {
                    "[!NOTE]" => Some(CalloutKind::Note),
                    "[!TIP]" => Some(CalloutKind::Tip),
                    "[!IMPORTANT]" => Some(CalloutKind::Important),
                    "[!WARNING]" => Some(CalloutKind::Warning),
                    "[!CAUTION]" => Some(CalloutKind::Caution),
                    _ => None,
                };
                if kind.is_some() {
                    callout = kind;
                    quote_lines.remove(0);
                }
            }
            let inner = quote_lines.join("\n");
            let inner_blocks = parse_blocks(&inner, details_counter);
            if !inner_blocks.is_empty() {
                out.push(MdBlock::Blockquote {
                    callout,
                    blocks: inner_blocks,
                });
            }
            continue;
        }

        if let Some((ordered, first_item)) = parse_list_line(raw_line) {
            let mut items = vec![first_item];
            i += 1;
            while i < lines.len() {
                if let Some((same_ord, item)) = parse_list_line(lines[i])
                    && same_ord == ordered
                {
                    items.push(item);
                    i += 1;
                } else {
                    break;
                }
            }
            out.push(MdBlock::List { ordered, items });
            continue;
        }

        if i + 1 < lines.len() {
            let next_t = lines[i + 1].trim();
            if next_t.len() >= 3 && next_t.chars().all(|c| c == '=') {
                out.push(MdBlock::Heading {
                    level: 1,
                    spans: parse_inline_spans(line_content),
                });
                i += 2;
                continue;
            }
            if next_t.len() >= 3 && next_t.chars().all(|c| c == '-') {
                out.push(MdBlock::Heading {
                    level: 2,
                    spans: parse_inline_spans(line_content),
                });
                i += 2;
                continue;
            }
        }

        let mut para = String::from(line_content);
        i += 1;
        while i < lines.len() {
            let nt = lines[i].trim();
            if nt.is_empty()
                || nt == SENTINEL_CENTER_ON
                || nt == SENTINEL_CENTER_OFF
                || nt.starts_with('#')
                || try_open_fence(nt, 0, 0).is_some()
                || nt.starts_with('>')
                || is_horizontal_rule(nt)
                || parse_list_line(lines[i]).is_some()
                || parse_media_only_items(nt).is_some()
            {
                break;
            }
            if i + 1 < lines.len() && nt.contains('|') && is_gfm_table_separator(lines[i + 1].trim())
            {
                break;
            }
            para.push(' ');
            para.push_str(nt);
            i += 1;
        }

        let spans = parse_inline_spans(&para);
        if !spans.is_empty() {
            out.push(MdBlock::Paragraph { spans, centered });
        }
    }
}

fn merge_adjacent_badge_rows(blocks: Vec<MdBlock>) -> Vec<MdBlock> {
    let mut merged: Vec<MdBlock> = Vec::with_capacity(blocks.len());
    for mut b in blocks {
        if let MdBlock::BadgeRow {
            ref mut items,
            centered,
        } = b
            && let Some(MdBlock::BadgeRow {
                items: prev,
                centered: prev_c,
            }) = merged.last_mut()
            && *prev_c == centered
        {
            prev.append(items);
            continue;
        }
        merged.push(b);
    }
    merged
}

fn is_horizontal_rule(s: &str) -> bool {
    let clean: String = s.chars().filter(|c| !c.is_whitespace()).collect();
    clean.len() >= 3
        && (clean.chars().all(|c| c == '-')
            || clean.chars().all(|c| c == '*')
            || clean.chars().all(|c| c == '_'))
}

fn parse_atx_heading(s: &str) -> Option<(u8, &str)> {
    let hashes = s.bytes().take_while(|&b| b == b'#').count();
    if !(1..=6).contains(&hashes) {
        return None;
    }
    let rest = s[hashes..].strip_prefix(' ')?;
    let cleaned = rest.trim().trim_end_matches('#').trim();
    Some((hashes as u8, cleaned))
}

fn is_gfm_table_separator(line: &str) -> bool {
    if !line.contains('-') || !line.contains('|') {
        return false;
    }
    let cells = split_gfm_table_row(line);
    !cells.is_empty()
        && cells.iter().all(|c| {
            let t = c.trim();
            !t.is_empty() && t.chars().all(|ch| matches!(ch, '-' | ':'))
        })
}

fn split_gfm_table_row(line: &str) -> Vec<String> {
    let trimmed = line.trim().trim_start_matches('|').trim_end_matches('|');
    trimmed
        .split('|')
        .map(|s| s.trim().to_string())
        .collect()
}

fn parse_list_line(raw: &str) -> Option<(bool, ListItem)> {
    let leading_spaces = raw.bytes().take_while(|&b| b == b' ').count();
    let indent = (leading_spaces / 2).min(4) as u8;
    let t = raw.trim_start();

    let (ordered, body) = if let Some(rest) = t
        .strip_prefix("- ")
        .or_else(|| t.strip_prefix("* "))
        .or_else(|| t.strip_prefix("+ "))
    {
        (false, rest)
    } else {
        let digits = t.bytes().take_while(|b| b.is_ascii_digit()).count();
        if digits > 0
            && let Some(after) = t[digits..].strip_prefix(". ").or_else(|| t[digits..].strip_prefix(") "))
        {
            (true, after)
        } else {
            return None;
        }
    };

    let (checked, text_part) = if let Some(rest) = body.strip_prefix("[x] ").or_else(|| body.strip_prefix("[X] ")) {
        (Some(true), rest)
    } else if let Some(rest) = body.strip_prefix("[ ] ") {
        (Some(false), rest)
    } else {
        (None, body)
    };

    let spans = parse_inline_spans(text_part);
    if spans.is_empty() {
        return None;
    }
    Some((
        ordered,
        ListItem {
            checked,
            indent,
            spans,
        },
    ))
}

fn parse_media_only_items(line: &str) -> Option<Vec<InlineMediaItem>> {
    let mut rest = line.trim();
    if rest.is_empty() {
        return None;
    }
    let mut items: Vec<InlineMediaItem> = Vec::new();

    while !rest.is_empty() {
        rest = skip_media_separators(rest);
        if rest.is_empty() {
            break;
        }
        if rest.starts_with("[![")
            && let Some((alt, img_url, href, consumed)) = parse_md_linked_image(rest)
        {
            items.push(InlineMediaItem {
                url: img_url,
                alt: decode_html_entities(&alt).trim().to_string(),
                link: Some(href),
                width_attr: None,
                height_attr: None,
            });
            rest = &rest[consumed..];
            continue;
        }
        if rest.starts_with("![")
            && let Some((alt, img_url, consumed)) = parse_md_image(rest)
        {
            items.push(InlineMediaItem {
                url: img_url,
                alt: decode_html_entities(&alt).trim().to_string(),
                link: None,
                width_attr: None,
                height_attr: None,
            });
            rest = &rest[consumed..];
            continue;
        }
        let lower_rest = rest.to_ascii_lowercase();
        if lower_rest.starts_with("<a")
            && matches!(lower_rest.as_bytes().get(2), Some(b' ' | b'\t' | b'\n'))
            && let Some((item, consumed)) = parse_html_linked_image(rest)
        {
            items.push(item);
            rest = &rest[consumed..];
            continue;
        }
        if lower_rest.starts_with("<img")
            && matches!(
                lower_rest.as_bytes().get(4),
                Some(b' ' | b'\t' | b'\n' | b'>' | b'/')
            )
            && let Some((item, consumed)) = parse_html_img(rest)
        {
            items.push(item);
            rest = &rest[consumed..];
            continue;
        }
        return None;
    }

    if items.is_empty() { None } else { Some(items) }
}

fn skip_media_separators(mut s: &str) -> &str {
    loop {
        let trimmed = s.trim_start();
        if let Some(rest) = trimmed
            .strip_prefix("&nbsp;")
            .or_else(|| trimmed.strip_prefix("|"))
            .or_else(|| trimmed.strip_prefix('·'))
            .or_else(|| trimmed.strip_prefix('•'))
        {
            s = rest;
            continue;
        }
        return trimmed;
    }
}

fn push_media_items(items: Vec<InlineMediaItem>, centered: bool, out: &mut Vec<MdBlock>) {
    let mut raster_row: Vec<InlineMediaItem> = Vec::new();
    let mut svg_badges: Vec<(String, String)> = Vec::new();

    for item in items {
        if is_svg_badge_url(&item.url) || is_non_raster_url(&item.url) {
            if !raster_row.is_empty() {
                out.push(MdBlock::MediaRow {
                    items: std::mem::take(&mut raster_row),
                    centered,
                });
            }
            if let Some(href) = item.link {
                let label = badge_label(&item.alt, &href);
                if !label.is_empty() {
                    svg_badges.push((label, href));
                }
            }
        } else {
            if !svg_badges.is_empty() {
                out.push(MdBlock::BadgeRow {
                    items: std::mem::take(&mut svg_badges),
                    centered,
                });
            }
            raster_row.push(item);
        }
    }

    if !raster_row.is_empty() {
        out.push(MdBlock::MediaRow {
            items: raster_row,
            centered,
        });
    }
    if !svg_badges.is_empty() {
        out.push(MdBlock::BadgeRow {
            items: svg_badges,
            centered,
        });
    }
}

fn extract_md_destination(raw: &str) -> String {
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix('<')
        && let Some(gt) = rest.find('>')
    {
        return rest[..gt].trim().to_string();
    }
    trimmed
        .split_whitespace()
        .next()
        .unwrap_or("")
        .trim_matches(['<', '>'])
        .to_string()
}

fn parse_md_image(s: &str) -> Option<(String, String, usize)> {
    let rest = s.strip_prefix("![")?;
    let close_b = rest.find(']')?;
    let alt = rest[..close_b].to_string();
    let after_b = rest[close_b + 1..].strip_prefix('(')?;
    let close_p = find_balanced_paren(after_b)?;
    let url = extract_md_destination(&after_b[..close_p]);
    let consumed = 2 + close_b + 1 + 1 + close_p + 1;
    Some((alt, url, consumed))
}

fn parse_md_linked_image(s: &str) -> Option<(String, String, String, usize)> {
    let inner = s.strip_prefix('[')?;
    let (alt, img_url, img_len) = parse_md_image(inner)?;
    let after_img = &inner[img_len..];
    let after_b = after_img.strip_prefix(']')?.strip_prefix('(')?;
    let close_p = find_balanced_paren(after_b)?;
    let href = extract_md_destination(&after_b[..close_p]);
    let consumed = 1 + img_len + 2 + close_p + 1;
    Some((alt, img_url, href, consumed))
}

fn parse_px_dimension(raw: &str) -> Option<u32> {
    let trimmed = raw.trim().trim_end_matches("px").trim();
    if trimmed.ends_with('%') {
        return None;
    }
    trimmed
        .parse::<f32>()
        .ok()
        .filter(|&v| v > 0.0 && v <= 4096.0)
        .map(|v| v.round() as u32)
}

fn parse_style_px(style: &str, prop: &str) -> Option<u32> {
    for decl in style.split(';') {
        let Some((k, v)) = decl.split_once(':') else {
            continue;
        };
        if k.trim().eq_ignore_ascii_case(prop) {
            return parse_px_dimension(v);
        }
    }
    None
}

fn parse_html_img(s: &str) -> Option<(InlineMediaItem, usize)> {
    let end = find_html_tag_end(s, 0)?;
    let tag = &s[1..end];
    let src = extract_html_attr(tag, "src")?;
    let alt = extract_html_attr(tag, "alt")
        .map(|a| decode_html_entities(&a).trim().to_string())
        .unwrap_or_default();
    let style = extract_html_attr(tag, "style");
    let width_attr = extract_html_attr(tag, "width")
        .and_then(|v| parse_px_dimension(&v))
        .or_else(|| style.as_deref().and_then(|st| parse_style_px(st, "width")));
    let height_attr = extract_html_attr(tag, "height")
        .and_then(|v| parse_px_dimension(&v))
        .or_else(|| style.as_deref().and_then(|st| parse_style_px(st, "height")));
    Some((
        InlineMediaItem {
            url: src,
            alt,
            link: None,
            width_attr,
            height_attr,
        },
        end + 1,
    ))
}

fn parse_html_linked_image(s: &str) -> Option<(InlineMediaItem, usize)> {
    let open_end = find_html_tag_end(s, 0)?;
    let href = extract_html_attr(&s[1..open_end], "href")?;
    let lower = s.to_ascii_lowercase();
    let close_a = lower[open_end + 1..].find("</a>")?;
    let inner = s[open_end + 1..open_end + 1 + close_a].trim();
    let inner_lower = inner.to_ascii_lowercase();
    if !inner_lower.starts_with("<img")
        || !matches!(
            inner_lower.as_bytes().get(4),
            Some(b' ' | b'\t' | b'\n' | b'>' | b'/')
        )
    {
        return None;
    }
    let (mut item, img_len) = parse_html_img(inner)?;
    let trailing = inner[img_len..].trim();
    if !trailing.is_empty() && !trailing.eq_ignore_ascii_case("</img>") {
        return None;
    }
    item.link = Some(href);
    Some((item, open_end + 1 + close_a + 4))
}

fn find_balanced_paren(s: &str) -> Option<usize> {
    let mut depth = 0usize;
    for (idx, ch) in s.char_indices() {
        match ch {
            '(' => depth += 1,
            ')' => {
                if depth == 0 {
                    return Some(idx);
                }
                depth -= 1;
            }
            _ => {}
        }
    }
    None
}

fn is_svg_badge_url(url: &str) -> bool {
    let l = url.to_ascii_lowercase();
    l.contains("shields.io")
        || l.contains("badgen.net")
        || l.contains("img.shields")
        || (l.contains("devins-badges") && (l.contains("/svg/") || l.ends_with(".svg")))
}

fn is_non_raster_url(url: &str) -> bool {
    let l = url.to_ascii_lowercase();
    l.ends_with(".svg") || l.contains(".svg?") || l.ends_with(".gif")
}

fn is_badge_hint(item: &InlineMediaItem) -> bool {
    let u = item.url.to_ascii_lowercase();
    if u.contains("badge")
        || u.contains("devins-badges")
        || u.contains("bstats.org")
        || u.contains("ko-fi.com/img")
    {
        return true;
    }
    if item.height_attr.is_some_and(|h| h <= 64) || item.width_attr.is_some_and(|w| w <= 280) {
        return true;
    }
    if item.link.is_none() {
        return false;
    }
    let alt = item.alt.to_ascii_lowercase();
    let badge_keywords = [
        "ko-fi",
        "kofi",
        "coffee",
        "donate",
        "patreon",
        "sponsor",
        "support",
        "discord",
        "available on",
        "requires",
        "supports",
        "fabric",
        "quilt",
        "neoforge",
        "forge",
        "modrinth",
        "curseforge",
        "github",
        "crowdin",
        "bisect",
        "wiki",
        "docs",
        "youtube",
        "bluesky",
        "twitter",
        "twitch",
    ];
    badge_keywords.iter().any(|k| alt.contains(k))
}

fn badge_label(alt: &str, href: &str) -> String {
    let clean = alt.trim();
    if !clean.is_empty() && clean.chars().count() <= 30 {
        return clean.to_string();
    }
    let l = href.to_ascii_lowercase();
    if l.contains("discord.") || l.contains("/discord") {
        "Discord".into()
    } else if l.contains("github.com") {
        "GitHub".into()
    } else if l.contains("modrinth.com") {
        "Modrinth".into()
    } else if l.contains("curseforge.com") {
        "CurseForge".into()
    } else if l.contains("ko-fi.com") || l.contains("/donate") {
        "Donate".into()
    } else if l.contains("patreon.com") {
        "Patreon".into()
    } else if l.contains("wiki") || l.contains("docs") {
        "Wiki".into()
    } else {
        "Link".into()
    }
}

pub fn parse_inline_spans(input: &str) -> Vec<InlineSpan> {
    let mut out = Vec::new();
    let style = InlineStyle::default();
    parse_inline_rec(input, style, &mut out);
    let mut merged: Vec<InlineSpan> = Vec::with_capacity(out.len());
    for sp in out {
        if sp.text.is_empty() {
            continue;
        }
        if let Some(prev) = merged.last_mut()
            && prev.bold == sp.bold
            && prev.italic == sp.italic
            && prev.code == sp.code
            && prev.strike == sp.strike
            && prev.link == sp.link
        {
            prev.text.push_str(&sp.text);
        } else {
            merged.push(sp);
        }
    }
    if let Some(first) = merged.first_mut() {
        let trimmed = first.text.trim_start().to_string();
        first.text = trimmed;
    }
    if let Some(last) = merged.last_mut() {
        let trimmed = last.text.trim_end().to_string();
        last.text = trimmed;
    }
    merged.retain(|s| !s.text.is_empty());
    merged
}

#[derive(Debug, Clone, Default)]
struct InlineStyle {
    bold: bool,
    italic: bool,
    code: bool,
    strike: bool,
    link: Option<String>,
}

fn push_text(out: &mut Vec<InlineSpan>, txt: &str, style: &InlineStyle) {
    let decoded = decode_html_entities(txt);
    if !decoded.is_empty() {
        out.push(InlineSpan {
            text: decoded,
            bold: style.bold,
            italic: style.italic,
            code: style.code,
            strike: style.strike,
            link: style.link.clone(),
        });
    }
}

fn parse_inline_rec(input: &str, style: InlineStyle, out: &mut Vec<InlineSpan>) {
    let bytes = input.as_bytes();
    let mut i = 0usize;
    let mut plain_start = 0usize;

    let flush_plain = |out: &mut Vec<InlineSpan>, from: usize, to: usize, st: &InlineStyle| {
        if to > from {
            push_text(out, &input[from..to], st);
        }
    };

    while i < bytes.len() {
        let rest = &input[i..];

        if bytes[i] == b'\\'
            && i + 1 < bytes.len()
            && matches!(
                bytes[i + 1],
                b'\\' | b'*' | b'_' | b'`' | b'[' | b']' | b'(' | b')' | b'~' | b'#' | b'<' | b'>'
            )
        {
            flush_plain(out, plain_start, i, &style);
            push_text(out, &input[i + 1..i + 2], &style);
            i += 2;
            plain_start = i;
            continue;
        }

        if bytes[i] == b'`' {
            let ticks = rest.bytes().take_while(|&b| b == b'`').count();
            let delim = &rest[..ticks];
            if let Some(rel_end) = rest[ticks..].find(delim) {
                flush_plain(out, plain_start, i, &style);
                let mut code_st = style.clone();
                code_st.code = true;
                let inner = &rest[ticks..ticks + rel_end];
                out.push(InlineSpan {
                    text: inner.to_string(),
                    bold: code_st.bold,
                    italic: code_st.italic,
                    code: true,
                    strike: code_st.strike,
                    link: code_st.link,
                });
                i += ticks + rel_end + ticks;
                plain_start = i;
                continue;
            }
        }

        if bytes[i] == b'<' {
            let lower_rest = rest.to_ascii_lowercase();
            if (lower_rest.starts_with("<https://")
                || lower_rest.starts_with("<http://")
                || lower_rest.starts_with("<mailto:"))
                && let Some(end_gt) = rest.find('>')
                && !rest[1..end_gt].chars().any(char::is_whitespace)
            {
                let url = rest[1..end_gt].to_string();
                flush_plain(out, plain_start, i, &style);
                let mut link_st = style.clone();
                link_st.link = Some(url.clone());
                push_text(out, &url, &link_st);
                i += end_gt + 1;
                plain_start = i;
                continue;
            }
            if lower_rest.starts_with("<a")
                && matches!(lower_rest.as_bytes().get(2), Some(b' ' | b'\t' | b'\n'))
                && let Some(open_end) = find_html_tag_end(rest, 0)
                && let Some(close_rel) = lower_rest[open_end + 1..].find("</a>")
            {
                flush_plain(out, plain_start, i, &style);
                let href = extract_html_attr(&rest[1..open_end], "href");
                let inner = &rest[open_end + 1..open_end + 1 + close_rel];
                let mut link_st = style.clone();
                if let Some(h) = href {
                    link_st.link = Some(h);
                }
                parse_inline_rec(inner, link_st, out);
                i += open_end + 1 + close_rel + 4;
                plain_start = i;
                continue;
            }
            if lower_rest.starts_with("<img")
                && matches!(
                    lower_rest.as_bytes().get(4),
                    Some(b' ' | b'\t' | b'\n' | b'>' | b'/')
                )
                && let Some((item, consumed)) = parse_html_img(rest)
            {
                flush_plain(out, plain_start, i, &style);
                if !item.alt.is_empty() && style.link.is_some() {
                    push_text(out, &item.alt, &style);
                }
                i += consumed;
                plain_start = i;
                continue;
            }
            if let Some((consumed, inner, tag_kind)) = parse_paired_inline_html(rest) {
                flush_plain(out, plain_start, i, &style);
                let mut next_st = style.clone();
                match tag_kind {
                    "b" | "strong" => next_st.bold = true,
                    "i" | "em" => next_st.italic = true,
                    "code" | "kbd" => next_st.code = true,
                    "s" | "del" | "strike" => next_st.strike = true,
                    _ => {}
                }
                if next_st.code {
                    push_text(out, &strip_all_html_tags(inner), &next_st);
                } else {
                    parse_inline_rec(inner, next_st, out);
                }
                i += consumed;
                plain_start = i;
                continue;
            }
            if let Some(gt) = find_html_tag_end(rest, 0)
                && is_html_tag_inner(&rest[1..gt])
            {
                flush_plain(out, plain_start, i, &style);
                i += gt + 1;
                plain_start = i;
                continue;
            }
        }

        if rest.starts_with("![")
            && let Some((alt, _url, consumed)) = parse_md_image(rest)
        {
            flush_plain(out, plain_start, i, &style);
            if !alt.trim().is_empty() && style.link.is_some() {
                push_text(out, alt.trim(), &style);
            }
            i += consumed;
            plain_start = i;
            continue;
        }

        if bytes[i] == b'['
            && let Some((label, url, consumed)) = parse_md_link(rest)
        {
            flush_plain(out, plain_start, i, &style);
            let mut link_st = style.clone();
            link_st.link = Some(url);
            parse_inline_rec(&label, link_st, out);
            i += consumed;
            plain_start = i;
            continue;
        }

        if rest.starts_with("***")
            && let Some(rel_end) = rest[3..].find("***")
            && rel_end > 0
        {
            flush_plain(out, plain_start, i, &style);
            let mut st = style.clone();
            st.bold = true;
            st.italic = true;
            parse_inline_rec(&rest[3..3 + rel_end], st, out);
            i += 3 + rel_end + 3;
            plain_start = i;
            continue;
        }

        if rest.starts_with("**") || (rest.starts_with("__") && is_word_boundary_before(input, i)) {
            let delim = &rest[..2];
            if let Some(rel_end) = rest[2..].find(delim)
                && rel_end > 0
                && !rest[2..2 + rel_end].starts_with(' ')
            {
                flush_plain(out, plain_start, i, &style);
                let mut st = style.clone();
                st.bold = true;
                parse_inline_rec(&rest[2..2 + rel_end], st, out);
                i += 2 + rel_end + 2;
                plain_start = i;
                continue;
            }
        }

        if rest.starts_with("~~")
            && let Some(rel_end) = rest[2..].find("~~")
            && rel_end > 0
        {
            flush_plain(out, plain_start, i, &style);
            let mut st = style.clone();
            st.strike = true;
            parse_inline_rec(&rest[2..2 + rel_end], st, out);
            i += 2 + rel_end + 2;
            plain_start = i;
            continue;
        }

        if (bytes[i] == b'*' || (bytes[i] == b'_' && is_word_boundary_before(input, i)))
            && i + 1 < bytes.len()
            && !bytes[i + 1].is_ascii_whitespace()
            && bytes[i + 1] != bytes[i]
        {
            let delim = bytes[i] as char;
            if let Some(rel_end) = find_closing_italic(&rest[1..], delim) {
                flush_plain(out, plain_start, i, &style);
                let mut st = style.clone();
                st.italic = true;
                parse_inline_rec(&rest[1..1 + rel_end], st, out);
                i += 1 + rel_end + 1;
                plain_start = i;
                continue;
            }
        }

        if style.link.is_none()
            && (rest.starts_with("https://") || rest.starts_with("http://"))
        {
            let url_len = rest
                .find(|c: char| c.is_whitespace() || matches!(c, '<' | '>' | '"' | '\''))
                .unwrap_or(rest.len());
            let mut url_str = &rest[..url_len];
            while let Some(last) = url_str.chars().last() {
                if matches!(last, '.' | ',' | ';' | ':' | '!' | '?' | ')') {
                    url_str = &url_str[..url_str.len() - last.len_utf8()];
                } else {
                    break;
                }
            }
            if url_str.len() > 10 {
                flush_plain(out, plain_start, i, &style);
                let mut link_st = style.clone();
                link_st.link = Some(url_str.to_string());
                push_text(out, url_str, &link_st);
                i += url_str.len();
                plain_start = i;
                continue;
            }
        }

        let ch_len = rest.chars().next().map(char::len_utf8).unwrap_or(1);
        i += ch_len;
    }

    flush_plain(out, plain_start, bytes.len(), &style);
}

fn is_word_boundary_before(s: &str, idx: usize) -> bool {
    if idx == 0 {
        return true;
    }
    s[..idx]
        .chars()
        .next_back()
        .is_none_or(|c| !c.is_alphanumeric())
}

fn find_closing_italic(rest: &str, delim: char) -> Option<usize> {
    let bytes = rest.as_bytes();
    for (idx, ch) in rest.char_indices() {
        if ch == delim {
            if idx == 0 {
                continue;
            }
            if bytes[idx - 1].is_ascii_whitespace() {
                continue;
            }
            if delim == '_'
                && rest[idx + 1..]
                    .chars()
                    .next()
                    .is_some_and(|n| n.is_alphanumeric())
            {
                continue;
            }
            return Some(idx);
        }
    }
    None
}

fn parse_md_link(s: &str) -> Option<(String, String, usize)> {
    let mut depth = 0usize;
    let mut close_bracket = None;
    for (idx, ch) in s.char_indices() {
        match ch {
            '[' => depth += 1,
            ']' => {
                depth = depth.saturating_sub(1);
                if depth == 0 {
                    close_bracket = Some(idx);
                    break;
                }
            }
            _ => {}
        }
    }
    let cb = close_bracket?;
    let after = s[cb + 1..].strip_prefix('(')?;
    let cp = find_balanced_paren(after)?;
    let label = s[1..cb].to_string();
    let url = extract_md_destination(&after[..cp]);
    if url.is_empty() {
        return None;
    }
    let consumed = cb + 1 + 1 + cp + 1;
    Some((label, url, consumed))
}

fn parse_paired_inline_html(s: &str) -> Option<(usize, &str, &'static str)> {
    let lower = s.to_ascii_lowercase();
    for tag in ["strong", "b", "em", "i", "code", "kbd", "del", "strike", "s"] {
        let open_prefix = format!("<{tag}");
        if lower.starts_with(&open_prefix) {
            let next_b = lower.as_bytes().get(open_prefix.len()).copied();
            if !matches!(next_b, Some(b'>' | b' ' | b'\t' | b'\n')) {
                continue;
            }
            let open_end = find_html_tag_end(s, 0)?;
            let close_pat = format!("</{tag}>");
            let close_rel = lower[open_end + 1..].find(&close_pat)?;
            let inner = &s[open_end + 1..open_end + 1 + close_rel];
            let consumed = open_end + 1 + close_rel + close_pat.len();
            return Some((consumed, inner, tag));
        }
    }
    None
}

fn extract_html_attr(tag: &str, attr: &str) -> Option<String> {
    let trimmed = tag.trim_start().trim_start_matches('<');
    let bytes = trimmed.as_bytes();
    let name_end = bytes
        .iter()
        .take_while(|b| !b.is_ascii_whitespace() && !matches!(**b, b'/' | b'>'))
        .count();
    let tag_name = &trimmed[..name_end];
    let mut i = name_end;

    while i < bytes.len() {
        while i < bytes.len() && (bytes[i].is_ascii_whitespace() || bytes[i] == b'/') {
            i += 1;
        }
        if i >= bytes.len() || bytes[i] == b'>' {
            break;
        }
        let attr_start = i;
        while i < bytes.len()
            && !bytes[i].is_ascii_whitespace()
            && !matches!(bytes[i], b'=' | b'>' | b'/')
        {
            i += 1;
        }
        let name = &trimmed[attr_start..i];
        if name.is_empty() {
            let step = trimmed[i..].chars().next().map_or(1, char::len_utf8);
            i += step;
            continue;
        }
        while i < bytes.len() && bytes[i].is_ascii_whitespace() {
            i += 1;
        }
        if i < bytes.len() && bytes[i] == b'=' {
            i += 1;
            while i < bytes.len() && bytes[i].is_ascii_whitespace() {
                i += 1;
            }
            if i >= bytes.len() {
                break;
            }
            if bytes[i] == b'"' || bytes[i] == b'\'' {
                let quote = bytes[i];
                i += 1;
                let val_start = i;
                let rel_end = trimmed[i..].find(quote as char)?;
                let val = &trimmed[val_start..val_start + rel_end];
                i = val_start + rel_end + 1;
                if name.eq_ignore_ascii_case(attr) {
                    return Some(decode_html_entities(val));
                }
            } else {
                let val_start = i;
                while i < bytes.len() && !bytes[i].is_ascii_whitespace() && bytes[i] != b'>' {
                    i += 1;
                }
                let mut val = &trimmed[val_start..i];
                if (i == bytes.len() || bytes[i] == b'>')
                    && (!val.contains("://") || tag_name.eq_ignore_ascii_case("img"))
                    && !val.ends_with("://")
                    && let Some(stripped) = val.strip_suffix('/')
                {
                    val = stripped;
                }
                if name.eq_ignore_ascii_case(attr) {
                    return Some(decode_html_entities(val));
                }
            }
        }
    }
    None
}

fn strip_all_html_tags(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let bytes = input.as_bytes();
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'<'
            && let Some(gt) = find_html_tag_end(input, i)
            && is_html_tag_inner(&input[i + 1..gt])
        {
            i = gt + 1;
            continue;
        }
        let Some(ch) = input[i..].chars().next() else {
            break;
        };
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

pub fn decode_html_entities(s: &str) -> String {
    if !s.contains('&') {
        return s.to_string();
    }
    let mut out = String::with_capacity(s.len());
    let mut rest = s;
    while let Some(amp) = rest.find('&') {
        out.push_str(&rest[..amp]);
        rest = &rest[amp..];
        if let Some(semi) = rest[1..].find(';')
            && semi <= 12
        {
            let entity = &rest[1..1 + semi];
            let decoded: Option<String> = match entity {
                "amp" => Some("&".into()),
                "lt" => Some("<".into()),
                "gt" => Some(">".into()),
                "quot" => Some("\"".into()),
                "apos" => Some("'".into()),
                "nbsp" => Some(" ".into()),
                "ndash" => Some("-".into()),
                "mdash" => Some("-".into()),
                "hellip" => Some("...".into()),
                "copy" => Some("(c)".into()),
                "bull" => Some("·".into()),
                "times" => Some("×".into()),
                "rarr" => Some("→".into()),
                "larr" => Some("←".into()),
                "trade" => Some("™".into()),
                "reg" => Some("®".into()),
                "lsquo" | "rsquo" => Some("'".into()),
                "ldquo" | "rdquo" => Some("\"".into()),
                e if e.starts_with("#x") || e.starts_with("#X") => {
                    u32::from_str_radix(&e[2..], 16)
                        .ok()
                        .and_then(char::from_u32)
                        .map(|c| c.to_string())
                }
                e if e.starts_with('#') => e[1..]
                    .parse::<u32>()
                    .ok()
                    .and_then(char::from_u32)
                    .map(|c| c.to_string()),
                _ => None,
            };
            if let Some(val) = decoded {
                out.push_str(&val);
                rest = &rest[1 + semi + 1..];
                continue;
            }
        }
        out.push('&');
        rest = &rest[1..];
    }
    out.push_str(rest);
    out
}

pub fn render_markdown<'a, M>(
    blocks: &'a [MdBlock],
    expanded_details: &'a HashSet<usize>,
    remote_images: &'a HashMap<String, RemoteImage>,
    content_max_width: f32,
    p: Palette,
    on_link: impl Fn(String) -> M + Copy + 'a,
    on_toggle_details: impl Fn(usize) -> M + Copy + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    let mut col = Column::new().spacing(10).width(Length::Fill);
    for block in blocks {
        col = col.push(render_block(
            block,
            expanded_details,
            remote_images,
            content_max_width,
            p,
            on_link,
            on_toggle_details,
        ));
    }
    col.into()
}

fn render_block<'a, M>(
    block: &'a MdBlock,
    expanded_details: &'a HashSet<usize>,
    remote_images: &'a HashMap<String, RemoteImage>,
    content_max_width: f32,
    p: Palette,
    on_link: impl Fn(String) -> M + Copy + 'a,
    on_toggle_details: impl Fn(usize) -> M + Copy + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    match block {
        MdBlock::Heading { level, spans } => {
            let size = match level {
                1 => 18.0,
                2 => 15.5,
                3 => 13.5,
                _ => 12.5,
            };
            let heading = render_rich_spans(spans, size, p.text_primary, true, false, p, on_link);
            if *level <= 2 {
                column![
                    heading,
                    container(Space::new().height(1))
                        .width(Length::Fill)
                        .height(1)
                        .style(move |_| container::Style {
                            background: Some(Background::Color(p.hairline_subtle)),
                            ..Default::default()
                        }),
                ]
                .spacing(5)
                .width(Length::Fill)
                .into()
            } else {
                heading
            }
        }
        MdBlock::Paragraph { spans, centered } => {
            let el = render_rich_spans(spans, 13.0, p.text_secondary, false, *centered, p, on_link);
            if *centered {
                container(el)
                    .width(Length::Fill)
                    .align_x(Horizontal::Center)
                    .into()
            } else {
                el
            }
        }
        MdBlock::CodeBlock { lang, code } => {
            let mut inner = Column::new().spacing(6).width(Length::Fill);
            if let Some(l) = lang {
                inner = inner.push(
                    text(l)
                        .size(10.5)
                        .mono_medium()
                        .nowrap()
                        .color(p.text_dim),
                );
            }
            inner = inner.push(
                text(code)
                    .size(12)
                    .mono()
                    .shaped()
                    .color(p.text_primary),
            );
            container(inner)
                .width(Length::Fill)
                .padding([10, 12])
                .style(p.inset_panel_style())
                .into()
        }
        MdBlock::Blockquote { callout, blocks } => {
            let (bar_color, label) = match callout {
                Some(CalloutKind::Note) => (Color::from_rgb(0.45, 0.65, 0.98), Some("Note")),
                Some(CalloutKind::Tip) => (p.accent_green, Some("Tip")),
                Some(CalloutKind::Important) => (Color::from_rgb(0.68, 0.54, 0.96), Some("Important")),
                Some(CalloutKind::Warning) => (p.accent_orange, Some("Warning")),
                Some(CalloutKind::Caution) => (p.accent_red, Some("Caution")),
                None => (p.hairline_strong, None),
            };
            let mut inner = Column::new().spacing(6).width(Length::Fill);
            if let Some(lbl) = label {
                inner = inner.push(text(lbl).size(12).medium().nowrap().color(bar_color));
            }
            for b in blocks {
                inner = inner.push(render_block(
                    b,
                    expanded_details,
                    remote_images,
                    (content_max_width - 28.0).max(240.0),
                    p,
                    on_link,
                    on_toggle_details,
                ));
            }
            container(
                row![
                    container(Space::new().width(3))
                        .width(3)
                        .height(Length::Fill)
                        .style(move |_| container::Style {
                            background: Some(Background::Color(bar_color)),
                            border: Border {
                                radius: 1.5.into(),
                                ..Default::default()
                            },
                            ..Default::default()
                        }),
                    container(inner).width(Length::Fill),
                ]
                .spacing(10)
                .width(Length::Fill),
            )
            .width(Length::Fill)
            .padding([8, 12])
            .style(p.inset_panel_style())
            .into()
        }
        MdBlock::List { ordered, items } => {
            let mut col = Column::new().spacing(4).width(Length::Fill);
            for (idx, item) in items.iter().enumerate() {
                let marker = if let Some(checked) = item.checked {
                    if checked { "[x]".to_string() } else { "[ ]".to_string() }
                } else if *ordered {
                    format!("{}.", idx + 1)
                } else {
                    "·".to_string()
                };
                let left_pad = (item.indent as f32) * 14.0;
                col = col.push(
                    container(
                        row![
                            text(marker)
                                .size(12.5)
                                .mono()
                                .nowrap()
                                .color(if item.checked == Some(true) {
                                    p.accent_green
                                } else {
                                    p.text_dim
                                }),
                            render_rich_spans(
                                &item.spans,
                                13.0,
                                p.text_secondary,
                                false,
                                false,
                                p,
                                on_link,
                            ),
                        ]
                        .spacing(8)
                        .align_y(Alignment::Start)
                        .width(Length::Fill),
                    )
                    .padding(Padding::new(0.0).left(left_pad))
                    .width(Length::Fill),
                );
            }
            col.into()
        }
        MdBlock::Table { headers, rows } => {
            let cols = rows
                .iter()
                .map(Vec::len)
                .fold(headers.len(), usize::max)
                .max(1);
            let mut tbl = Column::new().spacing(0).width(Length::Fill);
            if !headers.is_empty() {
                let mut hdr = Row::new().spacing(0).width(Length::Fill);
                for c_idx in 0..cols {
                    let cell_el: Element<'a, M> = if let Some(cell) = headers.get(c_idx) {
                        render_rich_spans(cell, 12.0, p.text_primary, true, false, p, on_link)
                    } else {
                        Space::new().into()
                    };
                    hdr = hdr.push(
                        container(cell_el)
                            .width(Length::FillPortion(1))
                            .padding([7, 10]),
                    );
                }
                tbl = tbl.push(
                    container(hdr)
                        .width(Length::Fill)
                        .style(move |_| container::Style {
                            background: Some(Background::Color(p.bg_raised)),
                            ..Default::default()
                        }),
                );
            }
            for (r_idx, r) in rows.iter().enumerate() {
                tbl = tbl.push(
                    container(Space::new().height(1))
                        .width(Length::Fill)
                        .height(1)
                        .style(move |_| container::Style {
                            background: Some(Background::Color(p.hairline_subtle)),
                            ..Default::default()
                        }),
                );
                let mut row_el = Row::new().spacing(0).width(Length::Fill);
                for c_idx in 0..cols {
                    let cell_el: Element<'a, M> = if let Some(spans) = r.get(c_idx) {
                        render_rich_spans(spans, 12.0, p.text_secondary, false, false, p, on_link)
                    } else {
                        Space::new().into()
                    };
                    row_el = row_el.push(
                        container(cell_el)
                            .width(Length::FillPortion(1))
                            .padding([6, 10]),
                    );
                }
                let striped = r_idx % 2 == 1;
                tbl = tbl.push(
                    container(row_el)
                        .width(Length::Fill)
                        .style(move |_| container::Style {
                            background: striped.then_some(Background::Color(p.bg_row_hover)),
                            ..Default::default()
                        }),
                );
            }
            container(tbl)
                .width(Length::Fill)
                .clip(true)
                .style(p.inset_panel_style())
                .into()
        }
        MdBlock::Details {
            id,
            summary,
            blocks,
        } => {
            let open = expanded_details.contains(id);
            let chevron = if open {
                SVG_CHEVRON_DOWN
            } else {
                SVG_CHEVRON_RIGHT
            };
            let trigger = Button::new(
                row![
                    icon_svg(chevron, 13.0, p.text_muted),
                    text(summary)
                        .size(12.5)
                        .medium()
                        .shaped()
                        .color(p.text_primary),
                ]
                .spacing(6)
                .align_y(Alignment::Center)
                .width(Length::Fill),
            )
            .on_press(on_toggle_details(*id))
            .style(p.ghost_button(6.0))
            .padding([8, 10])
            .width(Length::Fill);

            let mut card = column![trigger].width(Length::Fill);
            if open {
                card = card.push(
                    container(Space::new().height(1))
                        .width(Length::Fill)
                        .height(1)
                        .style(move |_| container::Style {
                            background: Some(Background::Color(p.hairline_subtle)),
                            ..Default::default()
                        }),
                );
                let mut inner = Column::new().spacing(8).width(Length::Fill);
                for b in blocks {
                    inner = inner.push(render_block(
                        b,
                        expanded_details,
                        remote_images,
                        (content_max_width - 24.0).max(240.0),
                        p,
                        on_link,
                        on_toggle_details,
                    ));
                }
                card = card.push(container(inner).padding([10, 12]).width(Length::Fill));
            }
            container(card)
                .width(Length::Fill)
                .clip(true)
                .style(p.inset_panel_style())
                .into()
        }
        MdBlock::MediaRow { items, centered } => {
            render_media_row(items, *centered, remote_images, content_max_width, p, on_link)
        }
        MdBlock::BadgeRow { items, centered } => {
            render_badge_pills(items, *centered, p, on_link)
        }
        MdBlock::Divider => container(Space::new().height(1))
            .width(Length::Fill)
            .height(1)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.hairline)),
                ..Default::default()
            })
            .into(),
    }
}

fn render_badge_pills<'a, M>(
    badges: &'a [(String, String)],
    centered: bool,
    p: Palette,
    on_link: impl Fn(String) -> M + Copy + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    let mut r = Row::new().spacing(6).align_y(Alignment::Center);
    for (label, href) in badges.iter().take(12) {
        r = r.push(render_single_badge_pill(label, href, p, on_link));
    }
    let wrapped = r
        .wrap()
        .vertical_spacing(6)
        .align_x(if centered {
            Horizontal::Center
        } else {
            Horizontal::Left
        });
    container(wrapped)
        .width(Length::Fill)
        .align_x(if centered {
            Horizontal::Center
        } else {
            Horizontal::Left
        })
        .into()
}

fn render_single_badge_pill<'a, M>(
    label: &str,
    href: &str,
    p: Palette,
    on_link: impl Fn(String) -> M + Copy + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    Button::new(
        container(
            row![
                text(label.to_string())
                    .size(11.5)
                    .medium()
                    .nowrap()
                    .color(p.text_primary),
                icon_svg(SVG_EXTERNAL, 11.0, p.text_muted),
            ]
            .spacing(5)
            .align_y(Alignment::Center),
        )
        .height(Length::Fill)
        .align_y(Vertical::Center),
    )
    .on_press(on_link(href.to_string()))
    .style(p.secondary_button())
    .height(Length::Fixed(28.0))
    .padding([0, 10])
    .into()
}

fn render_media_row<'a, M>(
    items: &'a [InlineMediaItem],
    centered: bool,
    remote_images: &'a HashMap<String, RemoteImage>,
    content_max_width: f32,
    p: Palette,
    on_link: impl Fn(String) -> M + Copy + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    let avail_w = content_max_width.clamp(280.0, 760.0);

    if items.len() == 1 {
        let item = &items[0];
        let loaded = remote_images.get(&item.url);
        let looks_like_badge = is_badge_hint(item)
            || loaded.is_some_and(|img| img.height <= 68 && img.width <= 460);

        if !looks_like_badge {
            let body: Element<'a, M> = if let Some(img) = loaded {
                let cap_w = item
                    .width_attr
                    .map(|w| (w as f32).min(avail_w))
                    .unwrap_or(avail_w);
                let cap_h = item
                    .height_attr
                    .map(|h| (h as f32).min(380.0))
                    .unwrap_or(340.0);
                let (dw, dh) = fit_image_size(img.width, img.height, cap_w, cap_h);
                container(
                    image(img.handle.clone())
                        .width(Length::Fixed(dw))
                        .height(Length::Fixed(dh))
                        .content_fit(iced::ContentFit::Contain)
                        .border_radius(8.0),
                )
                .width(Length::Fixed(dw))
                .height(Length::Fixed(dh))
                .clip(true)
                .style(move |_| container::Style {
                    border: Border {
                        radius: 8.0.into(),
                        color: p.hairline_subtle,
                        width: 1.0,
                    },
                    ..Default::default()
                })
                .into()
            } else if let Some(ref href) = item.link {
                render_single_badge_pill(&badge_label(&item.alt, href), href, p, on_link)
            } else if !item.alt.is_empty() {
                text(&item.alt).size(11.5).shaped().color(p.text_dim).into()
            } else {
                Space::new().height(0).into()
            };

            let clickable: Element<'a, M> = if let Some(ref href) = item.link
                && loaded.is_some()
            {
                Button::new(body)
                    .on_press(on_link(href.clone()))
                    .style(p.ghost_button(8.0))
                    .padding(0)
                    .into()
            } else {
                body
            };

            return container(clickable)
                .width(Length::Fill)
                .align_x(if centered {
                    Horizontal::Center
                } else {
                    Horizontal::Left
                })
                .into();
        }
    }

    let mut row_items = Row::new().spacing(8).align_y(Alignment::Center);
    let mut any_rendered = false;

    for item in items {
        let el: Element<'a, M> = if let Some(img) = remote_images.get(&item.url) {
            let is_compact = is_badge_hint(item)
                || (items.len() >= 2 && item.link.is_some() && img.height <= 140)
                || (img.height <= 68 && img.width <= 460);

            let (dw, dh) = if is_compact {
                let target_h = item
                    .height_attr
                    .map(|h| (h as f32).clamp(18.0, 52.0))
                    .unwrap_or(36.0);
                let target_w = item
                    .width_attr
                    .map(|w| (w as f32).clamp(24.0, avail_w.min(320.0)))
                    .unwrap_or_else(|| avail_w.min(320.0));
                fit_image_size(img.width, img.height, target_w, target_h)
            } else {
                let cap_w = item
                    .width_attr
                    .map(|w| (w as f32).min(avail_w))
                    .unwrap_or(if items.len() >= 2 {
                        ((avail_w - 8.0) / 2.0).max(160.0)
                    } else {
                        avail_w
                    });
                let cap_h = item
                    .height_attr
                    .map(|h| (h as f32).min(240.0))
                    .unwrap_or(160.0);
                fit_image_size(img.width, img.height, cap_w, cap_h)
            };

            let img_widget = image(img.handle.clone())
                .width(Length::Fixed(dw))
                .height(Length::Fixed(dh))
                .content_fit(iced::ContentFit::Contain)
                .border_radius(if is_compact { 6.0 } else { 8.0 });

            if let Some(ref href) = item.link {
                Button::new(img_widget)
                    .on_press(on_link(href.clone()))
                    .style(p.ghost_button(if is_compact { 6.0 } else { 8.0 }))
                    .padding(0)
                    .into()
            } else {
                img_widget.into()
            }
        } else if let Some(ref href) = item.link {
            render_single_badge_pill(&badge_label(&item.alt, href), href, p, on_link)
        } else if !item.alt.is_empty() {
            text(&item.alt).size(11.5).shaped().color(p.text_dim).into()
        } else {
            continue;
        };

        any_rendered = true;
        row_items = row_items.push(el);
    }

    if !any_rendered {
        return Space::new().height(0).into();
    }

    let wrapped = row_items
        .wrap()
        .vertical_spacing(8)
        .align_x(if centered {
            Horizontal::Center
        } else {
            Horizontal::Left
        });

    container(wrapped)
        .width(Length::Fill)
        .align_x(if centered {
            Horizontal::Center
        } else {
            Horizontal::Left
        })
        .into()
}

fn render_rich_spans<'a, M>(
    spans: &'a [InlineSpan],
    base_size: f32,
    base_color: Color,
    force_bold: bool,
    centered: bool,
    p: Palette,
    on_link: impl Fn(String) -> M + 'a,
) -> Element<'a, M>
where
    M: Clone + 'a,
{
    let (italic_font, bold_italic_font) = resolved_italic_fonts();
    let link_color = if p.is_dark {
        Color::from_rgb(0.490, 0.690, 0.980)
    } else {
        Color::from_rgb(0.145, 0.360, 0.840)
    };
    let code_bg = if p.is_dark {
        Color::from_rgba(1.0, 1.0, 1.0, 0.08)
    } else {
        Color::from_rgba(0.06, 0.08, 0.14, 0.07)
    };

    let built: Vec<iced::widget::text::Span<'a, String, Font>> = spans
        .iter()
        .map(|s| {
            let bold = force_bold || s.bold;
            let font = if s.code {
                FONT_MONO
            } else if bold && s.italic {
                bold_italic_font
            } else if bold {
                FONT_SANS_MEDIUM
            } else if s.italic {
                italic_font
            } else {
                FONT_SANS
            };
            let color = if s.link.is_some() {
                link_color
            } else if s.code || bold {
                p.text_primary
            } else {
                base_color
            };
            let mut sp = span(&s.text)
                .font(font)
                .size(if s.code { base_size - 0.5 } else { base_size })
                .color(color);
            if s.strike {
                sp = sp.strikethrough(true);
            }
            if s.code {
                sp = sp.background(code_bg);
            }
            if let Some(ref href) = s.link {
                sp = sp.link(href.clone()).underline(true);
            }
            sp
        })
        .collect();

    let rt = rich_text(built).on_link_click(on_link).size(base_size);
    if centered {
        rt.align_x(Horizontal::Center).width(Length::Shrink).into()
    } else {
        rt.width(Length::Fill).into()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_real_modrinth_mixed_html_and_markdown() {
        let doc = r#"
<p align="center">
  <a href="https://discord.gg/example"><img src="https://img.shields.io/discord/123" alt="Discord"></a>
  <a href="https://github.com/example/mod"><img src="https://img.shields.io/github/stars/a/b" alt="GitHub"></a>
</p>

# Sodium &amp; Rendering

Supports `fabric_api` and **high FPS** with *zero_stutter* and ~~old hacks~~.
Visit [Modrinth](https://modrinth.com/mod/sodium) or <a href="https://example.com">Docs</a>.

> [!WARNING]
> Do not mix **OptiFine** with Sodium.

| Feature | Status |
| --- | --- |
| Vulkan | Ready |
| OpenGL | Ready |

<details>
<summary>FAQ &#x27;Performance&#x27;</summary>
- [x] Works on `1.21.4`
- [ ] Legacy `1.12.2`
</details>

```toml
version = "0.6.13"
```
"#;
        let blocks = parse_modrinth_markdown(doc);

        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::BadgeRow { items, centered: true } if items.len() == 2
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Heading { level: 1, spans } if spans[0].text == "Sodium & Rendering"
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Blockquote {
                callout: Some(CalloutKind::Warning),
                ..
            }
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Table { headers, rows } if headers.len() == 2 && rows.len() == 2
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Details { summary, blocks, .. }
                if summary == "FAQ 'Performance'" && !blocks.is_empty()
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::CodeBlock { lang: Some(l), .. } if l == "toml"
        )));

        let para_spans = parse_inline_spans("Use `fabric_api` and my_custom_mod_id with _italic_");
        let joined: String = para_spans.iter().map(|s| s.text.as_str()).collect();
        assert_eq!(joined, "Use fabric_api and my_custom_mod_id with italic");
        assert!(para_spans.iter().any(|s| s.code && s.text == "fabric_api"));
        assert!(para_spans.iter().any(|s| s.italic && s.text == "italic"));
    }

    #[test]
    fn parses_sodium_cached_badges_and_centered_img_closing_tag() {
        let sodium = r#"
[![Buy me a coffee](https://cdn.modrinth.com/data/cached_images/b888841adf2a7d4d76c5274d634c205ee88e9e20.png)](https://caffeinemc.net/donate)
[![Join us on Discord](https://cdn.modrinth.com/data/cached_images/de7f2f606702569cd98fc1f6a0b29dbf817dd870.png)](https://caffeinemc.net/discord)

<center>
 <img src="https://cdn.modrinth.com/data/AANobbMI/images/5ca2e8f6c72f3d543dd3dc95b706964c5678d80e.png" alt="Sodium 0.4 Comparison" height="300"></img>
</center>

[![Available on Fabric](https://cdn.modrinth.com/data/cached_images/513035d1231a86dff137c74e04a5e64633593f10.png)](https://modrinth.com/mod/sodium/versions?l=fabric)
[![Available on Quilt](https://cdn.modrinth.com/data/cached_images/a9ee492fd1a5fcbcc14d4105aa27be63f2518529.png)](https://modrinth.com/mod/sodium/versions?l=quilt)
[![Available on NeoForge](https://cdn.modrinth.com/data/cached_images/b9ae07fbc26c08220b4856cb244f86904d0c172c.png)](https://modrinth.com/mod/sodium/versions?l=neoforge)
"#;
        let blocks = parse_modrinth_markdown(sodium);

        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::MediaRow { items, centered: false } if items.len() == 2 && is_badge_hint(&items[0])
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::MediaRow { items, centered: true }
                if items.len() == 1
                    && items[0].alt == "Sodium 0.4 Comparison"
                    && items[0].height_attr == Some(300)
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::MediaRow { items, centered: false } if items.len() == 3
        )));

        assert_eq!(fit_image_size(218, 41, 320.0, 36.0), (191.0, 36.0));
        assert_eq!(fit_image_size(120, 20, 320.0, 36.0), (120.0, 20.0));
        assert_eq!(fit_image_size(858, 484, 660.0, 340.0), (603.0, 340.0));
    }

    #[test]
    fn strip_comments_preserves_unmatched_and_code() {
        let unmatched_doc = r#"Uses `List<Style>` and `/reload <script>` and `<!--` safely.

Unmatched prose List<Style> and /reload <script> and <!-- stay non-truncating.

Trailing paragraph preserved."#;
        let unmatched_blocks = parse_modrinth_markdown(unmatched_doc);
        assert!(unmatched_blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.text.contains("Trailing paragraph preserved."))
        )));

        let doc = r#"<!-- real comment -->
<style>body { color: red; }</style>
<script type="text/javascript">alert(1)</script>

```html
<!-- keep comment -->
<style>keep</style>
```

~~~html
<script>keep</script>
~~~

> ```html
> <!-- keep quoted -->
> ```

After blocks."#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.text.contains("After blocks."))
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::CodeBlock { code, .. }
                if code.contains("<!-- keep comment -->") && code.contains("<style>keep</style>")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::CodeBlock { code, .. } if code.contains("<script>keep</script>")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Blockquote { blocks, .. }
                if blocks.iter().any(|inner| matches!(
                    inner,
                    MdBlock::CodeBlock { code, .. } if code.contains("<!-- keep quoted -->")
                ))
        )));
        assert!(!blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.text.contains("real comment") || s.text.contains("alert(1)"))
        )));
    }

    #[test]
    fn html_blocks_handle_self_closing_omitted_closes_and_unclosed_prefix() {
        let doc = r#"Mention `<details>` in code and unclosed <details> in prose and <details/>.

<details>
<summary>Real FAQ</summary>
Answer text
</details>

<table>
  <tr><td/><td>Important</td></tr>
</table>

<table>
  <tr><th>H1<th>H2
  <tr><td>A<td>B
</table>"#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Details { summary, blocks, .. }
                if summary == "Real FAQ" && !blocks.is_empty()
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Table { headers, rows }
                if rows.is_empty()
                    && headers.len() == 2
                    && headers[0].is_empty()
                    && headers[1].iter().any(|s| s.text == "Important")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Table { headers, rows }
                if headers.len() == 2
                    && rows.len() == 1
                    && rows[0].len() == 2
                    && rows[0][0].iter().any(|s| s.text == "A")
                    && rows[0][1].iter().any(|s| s.text == "B")
        )));
    }

    #[test]
    fn normalize_protects_inline_code_tilde_and_blockquoted_fences() {
        let doc = r#"Run `/tp <player> <x>`, `List<String>`, `<div>`, and `<br>`.

~~~html
<div align="center">Hello</div>
~~~

> ```html
> <div align="center">Quoted</div>
> ```

```inline``` followed by text.

<p>```rust
<div>after_p</div>
```
</p>"#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.code && s.text == "/tp <player> <x>")
                    && spans.iter().any(|s| s.code && s.text == "List<String>")
                    && spans.iter().any(|s| s.code && s.text == "<div>")
                    && spans.iter().any(|s| s.code && s.text == "<br>")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::CodeBlock { lang: Some(l), code }
                if l == "html" && code == r#"<div align="center">Hello</div>"#
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Blockquote { blocks, .. }
                if blocks.iter().any(|inner| matches!(
                    inner,
                    MdBlock::CodeBlock { lang: Some(l), code }
                        if l == "html" && code == r#"<div align="center">Quoted</div>"#
                ))
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.code && s.text == "inline")
                    && spans.iter().any(|s| s.text.contains("followed by text."))
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::CodeBlock { lang: Some(l), code }
                if l == "rust" && code == "<div>after_p</div>"
        )));
    }

    #[test]
    fn preserves_autolinks_and_angle_bracket_destinations() {
        let doc = r#"Visit <https://example.com/a>, <http://example.org/b>, <mailto:hi@example.com>, and [Docs](<https://example.com/docs>).

![Banner](<https://example.com/banner.png>)"#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.link.as_deref() == Some("https://example.com/a"))
                    && spans.iter().any(|s| s.link.as_deref() == Some("http://example.org/b"))
                    && spans.iter().any(|s| s.link.as_deref() == Some("mailto:hi@example.com"))
                    && spans.iter().any(|s| s.text == "Docs" && s.link.as_deref() == Some("https://example.com/docs"))
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::MediaRow { items, .. }
                if items.len() == 1 && items[0].url == "https://example.com/banner.png"
        )));
    }

    #[test]
    fn html_headings_lists_blockquotes_and_nested_centering() {
        let doc = r#"<h1>
  Multi Line
  Title
</h1>

<ul>
  <li><p>First item</p></li>
  <li>
    Second item
  </li>
</ul>

<blockquote>
  <p>Quote paragraph one</p>
  <p>Quote paragraph two</p>
</blockquote>

<div align="center">
  <p>Centered 1</p>
  <p>Centered 2</p>
</div>
<p>Left aligned</p>"#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Heading { level: 1, spans }
                if spans.iter().map(|s| s.text.as_str()).collect::<String>() == "Multi Line Title"
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::List { ordered: false, items }
                if items.len() == 2
                    && items[0].spans.iter().any(|s| s.text == "First item")
                    && items[1].spans.iter().any(|s| s.text == "Second item")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Blockquote { blocks, .. }
                if blocks.len() == 2
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, centered: true }
                if spans.iter().any(|s| s.text == "Centered 1")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, centered: true }
                if spans.iter().any(|s| s.text == "Centered 2")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, centered: false }
                if spans.iter().any(|s| s.text == "Left aligned")
        )));
    }

    #[test]
    fn multiline_html_linked_images_and_img_tags() {
        let doc = r#"<a
  href="https://discord.gg/a-very-long-invite-url-that-easily-exceeds-eighty-one-bytes-1234567890"
  target="_blank"
>
  <img
    src="https://img.shields.io/discord/123"
    alt="Discord"
  />
</a>

<img
  src="https://cdn.example.com/pic.png?width=960&height=540"
  alt="Preview"
  width="400"
  height="200"
>"#;

        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::BadgeRow { items, .. }
                if items.len() == 1
                    && items[0].0 == "Discord"
                    && items[0].1.starts_with("https://discord.gg/a-very-long-invite")
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::MediaRow { items, .. }
                if items.len() == 1
                    && items[0].url == "https://cdn.example.com/pic.png?width=960&height=540"
                    && items[0].alt == "Preview"
                    && items[0].width_attr == Some(400)
                    && items[0].height_attr == Some(200)
        )));
        assert!(!blocks.iter().any(|b| matches!(b, MdBlock::Paragraph { .. })));
    }

    #[test]
    fn extract_html_attr_and_strip_all_html_tags_edge_cases() {
        assert_eq!(
            extract_html_attr("a href=https://modrinth.com/mod/sodium", "href").as_deref(),
            Some("https://modrinth.com/mod/sodium")
        );
        assert_eq!(
            extract_html_attr("img src=https://example.com/a.png/", "src").as_deref(),
            Some("https://example.com/a.png")
        );
        assert_eq!(
            extract_html_attr(
                r#"img src="https://cdn.discordapp.com/img.png?width=960&height=540" width="400""#,
                "width"
            )
            .as_deref(),
            Some("400")
        );
        assert_eq!(
            extract_html_attr(r#"img data-src="https://bad" src="https://good""#, "src").as_deref(),
            Some("https://good")
        );
        assert_eq!(extract_html_attr(r#"div data-align="center""#, "align"), None);

        let doc = r#"<details>
<summary>Versions < 1.21</summary>
<pre><code>for (int i = 0; i < 10; i++)</code></pre>
</details>

Run <code>fps < 60</code> check."#;
        let blocks = parse_modrinth_markdown(doc);
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Details { summary, blocks, .. }
                if summary == "Versions < 1.21"
                    && blocks.iter().any(|inner| matches!(
                        inner,
                        MdBlock::CodeBlock { code, .. } if code == "for (int i = 0; i < 10; i++)"
                    ))
        )));
        assert!(blocks.iter().any(|b| matches!(
            b,
            MdBlock::Paragraph { spans, .. }
                if spans.iter().any(|s| s.code && s.text == "fps < 60")
        )));
    }
}
