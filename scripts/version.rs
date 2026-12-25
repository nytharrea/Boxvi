use std::env;
use std::io::{self, Read};
fn next(previous: &str, log: &str, stable: bool) -> Option<(u32, u32, u32)> {
    let first = previous.is_empty();
    let numbers: Vec<u32> = if first {
        vec![0, 0, 0]
    } else {
        previous
            .strip_prefix('v')
            .unwrap()
            .split('.')
            .map(|v| v.parse().unwrap())
            .collect()
    };
    let [mut a, mut b, mut c] = numbers[..] else {
        panic!("Invalid tag")
    };
    let mut level = 0;
    for text in log.split('\0') {
        let h = text.trim().lines().next().unwrap_or("");
        let Some((prefix, _)) = h.split_once(':') else {
            continue;
        };
        let kind = prefix.split('(').next().unwrap().trim_end_matches('!');
        let change = match kind {
            "feat" => 2,
            "fix" | "perf" | "ui" | "style" => 1,
            _ => continue,
        };
        level = level.max(
            if prefix.ends_with('!') || text.lines().any(|l| l.starts_with("BREAKING CHANGE:")) {
                3
            } else {
                change
            },
        );
    }
    if first {
        return Some((0, 1, 0));
    }
    if stable {
        assert_eq!(a, 0);
        return Some((1, 0, 0));
    }
    match level {
        0 => return None,
        3 if a > 0 => {
            a += 1;
            b = 0;
            c = 0
        }
        2 | 3 => {
            b += 1;
            c = 0
        }
        _ => c += 1,
    }
    assert!(b < 1000 && c < 1000 && a as u64 * 1000000 + b as u64 * 1000 + c as u64 <= 2100000000);
    Some((a, b, c))
}
fn main() {
    let mut input = String::new();
    io::stdin().read_to_string(&mut input).unwrap();
    if let Some((a, b, c)) = next(
        &env::args().nth(1).unwrap(),
        &input,
        env::args().nth(2).as_deref() == Some("true"),
    ) {
        println!("v{a}.{b}.{c}")
    }
}
#[test]
fn versions() {
    assert_eq!(next("", "Initial commit", false), Some((0, 1, 0)));
    assert_eq!(next("v0.1.0", "docs: info", false), None);
    assert_eq!(
        next("v0.1.1", "fix: a\0feat(tv): b", false),
        Some((0, 2, 0))
    );
    assert_eq!(next("v1.1.1", "feat!: a", false), Some((2, 0, 0)));
}
