use crate::models::{MarkdownBlock, MarkdownBlockKind, MarkdownSpan, MarkdownSpanKind};

/// Parses Assistant markdown text into structured blocks + inline spans in Rust
/// so Jetpack Compose only renders styled spans with zero regex/string parsing in Kotlin.
pub fn parse_ai_markdown(raw: &str) -> Vec<MarkdownBlock> {
    let normalized = raw.replace("\r\n", "\n");
    let lines: Vec<&str> = normalized.lines().collect();
    let mut blocks = Vec::new();
    let mut i = 0;

    while i < lines.len() {
        let line = lines[i];
        let trimmed = line.trim();

        if trimmed.is_empty() {
            i += 1;
            continue;
        }

        // Fenced code block ```lang ... ```
        if let Some(rest) = trimmed.strip_prefix("```") {
            let lang = rest.trim().to_string();
            i += 1;
            let mut code_lines = Vec::new();
            while i < lines.len() && !lines[i].trim().starts_with("```") {
                code_lines.push(lines[i]);
                i += 1;
            }
            if i < lines.len() {
                i += 1; // consume closing ```
            }
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::CodeBlock,
                level: 0,
                prefix: String::new(),
                language: lang,
                raw_text: code_lines.join("\n"),
                spans: Vec::new(),
                cells: Vec::new(),
            });
            continue;
        }

        // Horizontal divider
        if trimmed == "---" || trimmed == "***" || trimmed == "___" {
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Divider,
                level: 0,
                prefix: String::new(),
                language: String::new(),
                raw_text: String::new(),
                spans: Vec::new(),
                cells: Vec::new(),
            });
            i += 1;
            continue;
        }

        // Markdown heading (# .. ######)
        let hash_count = trimmed.chars().take_while(|&c| c == '#').count();
        if (1..=6).contains(&hash_count) && trimmed[hash_count..].starts_with(' ') {
            let text = trimmed[hash_count + 1..].trim();
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Heading,
                level: hash_count as i32,
                prefix: String::new(),
                language: String::new(),
                raw_text: text.to_string(),
                spans: parse_inline_spans(text),
                cells: Vec::new(),
            });
            i += 1;
            continue;
        }

        // Markdown table row (| col1 | col2 |) — skip separator rows like |---|---|
        if trimmed.starts_with('|') && trimmed.ends_with('|') && trimmed.len() >= 3 {
            let inner = &trimmed[1..trimmed.len() - 1];
            let cells: Vec<String> = inner.split('|').map(|c| c.trim().to_string()).collect();
            let is_sep = cells
                .iter()
                .all(|c| !c.is_empty() && c.chars().all(|ch| matches!(ch, '-' | ':' | ' ')));
            if !is_sep {
                blocks.push(MarkdownBlock {
                    kind: MarkdownBlockKind::TableRow,
                    level: 0,
                    prefix: String::new(),
                    language: String::new(),
                    raw_text: trimmed.to_string(),
                    spans: Vec::new(),
                    cells,
                });
            }
            i += 1;
            continue;
        }

        // Blockquote (> ...)
        if let Some(rest) = trimmed.strip_prefix('>') {
            let text = rest.trim();
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Quote,
                level: 0,
                prefix: String::new(),
                language: String::new(),
                raw_text: text.to_string(),
                spans: parse_inline_spans(text),
                cells: Vec::new(),
            });
            i += 1;
            continue;
        }

        // Bullet item (- , * , • )
        if let Some(rest) = trimmed
            .strip_prefix("- ")
            .or_else(|| trimmed.strip_prefix("* "))
            .or_else(|| trimmed.strip_prefix("• "))
        {
            let text = rest.trim();
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Bullet,
                level: 0,
                prefix: "•".into(),
                language: String::new(),
                raw_text: text.to_string(),
                spans: parse_inline_spans(text),
                cells: Vec::new(),
            });
            i += 1;
            continue;
        }

        // Numbered list item (1. ...)
        if let Some((num, rest)) = parse_numbered_prefix(trimmed) {
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Numbered,
                level: 0,
                prefix: format!("{num}."),
                language: String::new(),
                raw_text: rest.to_string(),
                spans: parse_inline_spans(rest),
                cells: Vec::new(),
            });
            i += 1;
            continue;
        }

        // Paragraph — merge consecutive plain lines
        let mut para = vec![trimmed];
        i += 1;
        while i < lines.len() {
            let nxt = lines[i].trim();
            if nxt.is_empty()
                || nxt.starts_with("```")
                || nxt.starts_with('#')
                || nxt.starts_with('>')
                || nxt.starts_with("- ")
                || nxt.starts_with("* ")
                || nxt.starts_with("• ")
                || nxt.starts_with('|')
                || nxt == "---"
                || parse_numbered_prefix(nxt).is_some()
            {
                break;
            }
            para.push(nxt);
            i += 1;
        }
        let joined = para.join("\n");
        blocks.push(MarkdownBlock {
            kind: MarkdownBlockKind::Paragraph,
            level: 0,
            prefix: String::new(),
            language: String::new(),
            raw_text: joined.clone(),
            spans: parse_inline_spans(&joined),
            cells: Vec::new(),
        });
    }

    blocks
}

fn parse_numbered_prefix(s: &str) -> Option<(&str, &str)> {
    let dot_pos = s.find(". ")?;
    if dot_pos == 0 || dot_pos > 3 {
        return None;
    }
    let num = &s[..dot_pos];
    if num.chars().all(|c| c.is_ascii_digit()) {
        Some((num, s[dot_pos + 2..].trim()))
    } else {
        None
    }
}

pub fn parse_inline_spans(text: &str) -> Vec<MarkdownSpan> {
    let mut out: Vec<MarkdownSpan> = Vec::new();
    let bytes = text.as_bytes();
    let len = bytes.len();
    let mut i = 0;
    let mut plain_start = 0;

    let flush_plain = |out: &mut Vec<MarkdownSpan>, s: &str, start: usize, end: usize| {
        if end > start {
            out.push(MarkdownSpan {
                kind: MarkdownSpanKind::Plain,
                text: s[start..end].to_string(),
                url: None,
            });
        }
    };

    while i < len {
        // Inline code `...`
        if bytes[i] == b'`'
            && let Some(end_rel) = text[i + 1..].find('`')
            && end_rel > 0
        {
            flush_plain(&mut out, text, plain_start, i);
            let inner = &text[i + 1..i + 1 + end_rel];
            out.push(MarkdownSpan {
                kind: MarkdownSpanKind::Code,
                text: inner.to_string(),
                url: None,
            });
            i = i + 2 + end_rel;
            plain_start = i;
            continue;
        }

        // Bold **...**
        if i + 1 < len
            && bytes[i] == b'*'
            && bytes[i + 1] == b'*'
            && let Some(end_rel) = text[i + 2..].find("**")
            && end_rel > 0
        {
            flush_plain(&mut out, text, plain_start, i);
            let inner = &text[i + 2..i + 2 + end_rel];
            out.push(MarkdownSpan {
                kind: MarkdownSpanKind::Bold,
                text: inner.to_string(),
                url: None,
            });
            i = i + 4 + end_rel;
            plain_start = i;
            continue;
        }

        // Link [label](https://...)
        if bytes[i] == b'['
            && let Some(close_br) = text[i + 1..].find("](")
            && let Some(close_par) = text[i + 1 + close_br + 2..].find(')')
        {
            let label = &text[i + 1..i + 1 + close_br];
            let url = &text[i + 1 + close_br + 2..i + 1 + close_br + 2 + close_par];
            if url.starts_with("https://") || url.starts_with("http://") {
                flush_plain(&mut out, text, plain_start, i);
                out.push(MarkdownSpan {
                    kind: MarkdownSpanKind::Link,
                    text: label.to_string(),
                    url: Some(url.to_string()),
                });
                i = i + 1 + close_br + 2 + close_par + 1;
                plain_start = i;
                continue;
            }
        }

        // Italic *...* (single asterisk not followed by space or asterisk)
        if bytes[i] == b'*'
            && i + 1 < len
            && bytes[i + 1] != b'*'
            && bytes[i + 1] != b' '
            && let Some(end_rel) = text[i + 1..].find('*')
            && end_rel > 0
        {
            flush_plain(&mut out, text, plain_start, i);
            let inner = &text[i + 1..i + 1 + end_rel];
            out.push(MarkdownSpan {
                kind: MarkdownSpanKind::Italic,
                text: inner.to_string(),
                url: None,
            });
            i = i + 2 + end_rel;
            plain_start = i;
            continue;
        }

        // Advance by one full UTF-8 char
        let ch_len = text[i..].chars().next().map(char::len_utf8).unwrap_or(1);
        i += ch_len;
    }

    flush_plain(&mut out, text, plain_start, len);
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_headings_bullets_code_and_spans() {
        let md = "## Summary\n\n- **Ubuntu** is at `72%` ([TorBox](https://torbox.app))\n\n```bash\necho ok\n```";
        let blocks = parse_ai_markdown(md);
        assert_eq!(blocks.len(), 3);
        assert_eq!(blocks[0].kind, MarkdownBlockKind::Heading);
        assert_eq!(blocks[0].level, 2);
        assert_eq!(blocks[1].kind, MarkdownBlockKind::Bullet);
        assert!(
            blocks[1]
                .spans
                .iter()
                .any(|s| s.kind == MarkdownSpanKind::Bold && s.text == "Ubuntu")
        );
        assert!(
            blocks[1]
                .spans
                .iter()
                .any(|s| s.kind == MarkdownSpanKind::Code && s.text == "72%")
        );
        assert!(
            blocks[1]
                .spans
                .iter()
                .any(|s| s.kind == MarkdownSpanKind::Link
                    && s.url.as_deref() == Some("https://torbox.app"))
        );
        assert_eq!(blocks[2].kind, MarkdownBlockKind::CodeBlock);
        assert_eq!(blocks[2].language, "bash");
        assert_eq!(blocks[2].raw_text, "echo ok");
    }
}
