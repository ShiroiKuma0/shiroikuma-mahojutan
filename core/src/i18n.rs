// fork: the language of the messages the desktop app shows — the lines of the output box, the
// progress details and the errors that reach the window. English by default; the desktop
// frontend sets it at start and on every change through the `set_language` command.
//
// Only what a person reads is translated. Everything a machine reads stays as it is: the wire
// protocol, the control requests, BLE UUIDs, nmcli/iw arguments and their parsing, file names,
// JSON keys, and the lines that only go to stdout or a trace file.

use std::sync::atomic::{AtomicBool, Ordering};

static JAPANESE: AtomicBool = AtomicBool::new(false);

/// "ja" (or "ja-JP" and the like) selects Japanese; anything else English.
pub fn set_language(lang: &str) {
    JAPANESE.store(wants_japanese(lang), Ordering::Relaxed);
}

fn wants_japanese(lang: &str) -> bool {
    let lang = lang.trim().to_ascii_lowercase();
    lang == "ja" || lang.starts_with("ja-") || lang.starts_with("ja_")
}

pub fn is_japanese() -> bool {
    JAPANESE.load(Ordering::Relaxed)
}

/// The text in the chosen language, for a message without arguments.
pub fn tr<'a>(en: &'a str, ja: &'a str) -> &'a str {
    if is_japanese() {
        ja
    } else {
        en
    }
}

/// `format!` in the chosen language: `trf!("File {} of {}", "{} / {} 件目", i, n)`. Both format
/// strings take the same arguments in the same order.
#[macro_export]
macro_rules! trf {
    ($en:literal, $ja:literal $(, $arg:expr)* $(,)?) => {
        if $crate::i18n::is_japanese() {
            format!($ja $(, $arg)*)
        } else {
            format!($en $(, $arg)*)
        }
    };
}

#[cfg(test)]
mod tests {
    // The global is never switched here: other tests read English messages in parallel.
    #[test]
    fn picks_by_tag() {
        assert!(super::wants_japanese("ja"));
        assert!(super::wants_japanese("ja-JP"));
        assert!(!super::wants_japanese("en-US"));
        assert!(!super::wants_japanese(""));
        assert_eq!(trf!("{} files", "{} 件", 3), "3 files");
    }
}
