# ClipMaster

ClipMaster is an offline-first Android clipboard vault. It stores copied text and links locally, accepts images and files through Android's Share menu, and lets users search, copy/share, pin, and delete saved items.

## Features
- Local SQLite storage; saved items remain available offline.
- Clipboard capture while the app is in the foreground (Android restricts background clipboard access).
- Share text, images, and files from other apps into ClipMaster.
- Search and filter by Text, Image, Link, and File.
- Pin important clips and share saved attachments.
- Private app storage for imported attachments.

## Build
Open with Android Studio or run `gradle :app:assembleDebug` with Android SDK 36 and JDK 17.

Package id is retained as `com.pocketvm` for continuity with the existing PocketVM installation. The app identity and launcher label are now ClipMaster.
