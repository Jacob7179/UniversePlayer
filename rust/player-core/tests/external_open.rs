#[path = "../src/external_open.rs"]
mod external_open;

use external_open::classify_external_open;

#[test]
fn accepts_audio_by_mime_type_and_by_extension() {
    let verdicts = classify_external_open(
        "content://media/external/audio/media/42\taudio/flac\t\n\
         content://com.example.provider/track\tapplication/octet-stream\tSong.FLAC\n\
         file:///storage/emulated/0/Music/two.ogg\t\t\n\
         content://com.example.provider/voice\tapplication/ogg\tvoice\n",
    );
    assert_eq!(
        verdicts,
        "A\tcontent://media/external/audio/media/42\n\
         A\tcontent://com.example.provider/track\n\
         A\tfile:///storage/emulated/0/Music/two.ogg\n\
         A\tcontent://com.example.provider/voice\n",
    );
}

#[test]
fn recognises_playlists_by_mime_type_and_by_extension() {
    let verdicts = classify_external_open(
        "content://com.example.provider/list\taudio/x-mpegurl\tlist\n\
         content://com.example.provider/other\t\tMixtape.M3U8\n\
         file:///storage/emulated/0/Music/old.m3u\ttext/plain\told.m3u\n",
    );
    assert_eq!(
        verdicts,
        "P\tcontent://com.example.provider/list\n\
         P\tcontent://com.example.provider/other\n\
         P\tfile:///storage/emulated/0/Music/old.m3u\n",
    );
}

#[test]
fn rejects_remote_non_audio_and_mislabelled_containers() {
    let verdicts = classify_external_open(
        "https://example.com/track.mp3\taudio/mpeg\ttrack.mp3\n\
         content://com.example.provider/photo\timage/png\tphoto.png\n\
         content://com.example.provider/clip\tvideo/mp4\tclip.mp4\n\
         content://com.example.provider/notes\ttext/plain\tnotes.txt\n\
         content://com.example.provider/sheet\tapplication/octet-stream\talbum.cue\n",
    );
    assert_eq!(
        verdicts,
        "R\thttps://example.com/track.mp3\n\
         R\tcontent://com.example.provider/photo\n\
         R\tcontent://com.example.provider/clip\n\
         R\tcontent://com.example.provider/notes\n\
         R\tcontent://com.example.provider/sheet\n",
    );
}

#[test]
fn keeps_arrival_order_and_drops_duplicates_and_blank_lines() {
    let verdicts = classify_external_open(
        "\n\
         content://com.example.provider/b.mp3\taudio/mpeg\tb.mp3\n\
         content://com.example.provider/list.m3u8\t\tlist.m3u8\n\
         content://com.example.provider/b.mp3\taudio/mpeg\tb.mp3\n\
         content://com.example.provider/a.flac\taudio/flac\ta.flac\n",
    );
    assert_eq!(
        verdicts,
        "A\tcontent://com.example.provider/b.mp3\n\
         P\tcontent://com.example.provider/list.m3u8\n\
         A\tcontent://com.example.provider/a.flac\n",
    );
}
