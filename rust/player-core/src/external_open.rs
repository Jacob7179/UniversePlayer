//! Classification of files another app hands to the player.
//!
//! The Android side only collects candidates (URI, MIME type, display name)
//! and acts on the verdicts returned here. Keeping the decision in the core
//! means the file manager, the share sheet, and any future entry point all
//! agree on what counts as a track, a playlist, or neither.
//!
//! Wire format, one candidate per line: `uri \t mime-type \t display-name`.
//! The reply carries one line per distinct candidate, in arrival order:
//! `A \t uri` for audio, `P \t uri` for a playlist, `R \t uri` for rejected.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ExternalOpenKind {
    Audio,
    Playlist,
    Rejected,
}

impl ExternalOpenKind {
    fn code(self) -> char {
        match self {
            Self::Audio => 'A',
            Self::Playlist => 'P',
            Self::Rejected => 'R',
        }
    }
}

/// Extensions the library importer can index, mirrored from the Kotlin side
/// so an external open never accepts a file the importer would then drop.
const AUDIO_EXTENSIONS: &[&str] = &[
    "aac", "aif", "aiff", "alac", "ape", "caf", "dff", "dsf", "flac", "m4a", "mka", "mp3", "mp4",
    "oga", "ogg", "opus", "tta", "wav", "wv",
];

const PLAYLIST_MIME_TYPES: &[&str] = &[
    "application/vnd.apple.mpegurl",
    "application/x-mpegurl",
    "audio/mpegurl",
    "audio/x-mpegurl",
];

pub fn classify_external_open(candidates: &str) -> String {
    let mut seen: Vec<&str> = Vec::new();
    let mut verdicts = String::new();
    for line in candidates.lines() {
        let mut fields = line.splitn(3, '\t');
        let uri = fields.next().unwrap_or_default().trim();
        if uri.is_empty() || seen.contains(&uri) {
            continue;
        }
        seen.push(uri);
        let mime = fields
            .next()
            .unwrap_or_default()
            .trim()
            .to_ascii_lowercase();
        let name = fields.next().unwrap_or_default().trim();
        let kind = classify(uri, &mime, name);
        verdicts.push(kind.code());
        verdicts.push('\t');
        verdicts.push_str(uri);
        verdicts.push('\n');
    }
    verdicts
}

fn classify(uri: &str, mime: &str, name: &str) -> ExternalOpenKind {
    let scheme = uri
        .split_once(':')
        .map(|(scheme, _)| scheme.to_ascii_lowercase())
        .unwrap_or_default();
    if scheme != "content" && scheme != "file" {
        return ExternalOpenKind::Rejected;
    }
    let extension = extension_of(name).or_else(|| extension_of(uri));
    if PLAYLIST_MIME_TYPES.contains(&mime) || matches!(extension.as_deref(), Some("m3u" | "m3u8")) {
        return ExternalOpenKind::Playlist;
    }
    // A container extension must not smuggle in a video or an image that
    // the sender already labelled as one.
    if mime.starts_with("video/") || mime.starts_with("image/") || mime.starts_with("text/") {
        return ExternalOpenKind::Rejected;
    }
    if mime.starts_with("audio/") || mime == "application/ogg" {
        return ExternalOpenKind::Audio;
    }
    match extension {
        Some(extension) if AUDIO_EXTENSIONS.contains(&extension.as_str()) => {
            ExternalOpenKind::Audio
        }
        _ => ExternalOpenKind::Rejected,
    }
}

fn extension_of(value: &str) -> Option<String> {
    let path = value.split(['?', '#']).next().unwrap_or_default();
    let file = path.rsplit('/').next().unwrap_or_default();
    let (_, extension) = file.rsplit_once('.')?;
    if extension.is_empty() || extension.len() > 8 {
        return None;
    }
    Some(extension.to_ascii_lowercase())
}
