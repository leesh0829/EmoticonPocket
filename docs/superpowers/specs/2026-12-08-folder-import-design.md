# Folder to emoticon pack

Selecting a folder creates one pack named after that folder and imports its immediate PNG/GIF/WebP/JPEG files. This removes individual file selection and manual pack assignment on a phone. Nested folders are not traversed. Existing packs/files are preserved, including when folder names match.

Use Android's folder picker and DocumentsContract with the user's tree grant; no filesystem paths or broad storage permission. Copy original file bytes through StickerStore, preserving animation, names and existing size/dimension/count limits. Non-image entries are skipped; unreadable images are reported separately. Empty, inaccessible or entirely rejected selections must not create empty packs. Metadata failure rolls back newly imported copies/pack.

MainActivity gains a prominent folder-import button beside the existing image-import flow. Work runs off the UI thread. Disable both import buttons during an import; show completion/failure counts and select the created pack. Retain the job across configuration changes without retaining an Activity. Picker cancellation changes nothing. Cloud listings still loading are reported as retryable rather than silently treated as empty.

Approach: reuse the existing internal-copy store and pack metadata, with a focused FolderImporter and a retained ImportSession. Direct filesystem traversal cannot read SAF providers; adding a ZIP format is unnecessary for the requested folder workflow.

Release: 0.2/versionCode16, same package/signing identity. Update public usage/release notes. Validate JVM tests and signed builds in WSL; publish and verify the release assets. Physical Samsung folder-picker interaction requires device testing.
