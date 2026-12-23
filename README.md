# WordDaily chat notification renderer

Standalone Flutter Android notification plugin for WordDaily. This repository contains only the Dart platform bridge, native renderer, local notification cache/state helpers and tests. It contains no application pages, Firebase configuration, service-account files, backend code or credentials.

The host application's existing FCM dispatcher invokes this plugin. The plugin registers no Firebase messaging service or listener and does not create calls, media connections or backend notification delivery. CallKit is a separate dependency and is unchanged.

Add this Git repository as the `worddaily_chat_notifications` dependency, pinned to a reviewed commit. The package lives at the repository root; no Git subdirectory path is required. Run `flutter pub get` and `flutter test` to validate the Dart bridge. Android sources target SDK36/minSDK23; Robolectric tests are included under `android/src/test`.

The app controls enablement, account ownership and privacy. Publishing this library does not activate notification delivery. Notification history is a bounded local cache and does not replace authoritative chat storage or server authorization.
