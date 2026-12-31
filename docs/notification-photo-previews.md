# Collapsed and expanded conversation photos

The Android renderer now supplies explicit compact, expanded and heads-up RemoteViews instead of relying on each manufacturer's MessagingStyle avatar placement. Native MessagingStyle metadata, full retained message history, conversation grouping, tap routing, dismissal and privacy are preserved.

Direct messages use the sender picture. Group notifications use `conversationAvatarUrl` for the group header and `senderAvatarUrl` for the sender message rows after expansion. Collapsed and heads-up group rows display only the group image; sender thumbnails are hidden there. A missing group picture uses the existing WD fallback; a sender portrait is never presented as the group's photo. Expanded display shows the latest four rows; the native history is unchanged.

The compact body fits Android's 48dp custom-content budget. Android retains its app identity header and system expand/collapse controls. Existing notification channel, small icon and account-isolated image downloads/cache are unchanged. Private/redacted notifications never attach these layouts or download images. Late image completion updates existing notifications silently and cannot revive dismissed/read/account-switched notifications.

Seven new tests run on API 28 and API 35 (14 cases), exercising actual RemoteViews and the platform recovered compact template. The full 54-test native suite and release AAR compilation pass. An installed APK/OEM acceptance test is still required; emulated framework tests do not prove the appearance on every phone.

No app-side layout can display an image URL the backend did not send or an inaccessible image. Existing `WDChatImage` diagnostics distinguish `missing_group_metadata`, rejected URLs and download failures without logging URLs, tokens, names or messages. Existing FCM field names and backend contracts are unchanged. This package does not deploy Oracle, Firebase Functions, rules or SQL.
