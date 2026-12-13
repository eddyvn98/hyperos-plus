# Alpha05 account connectors — local setup required

No credentials or OAuth app registration are supplied. Use authorized test accounts first, not production corporate data. No service account, app-only Graph permission, passwords, copied access tokens or client secret.

## Google
- Google Cloud Console: enable Gmail API and Google Calendar API; configure OAuth consent screen/test users; create Android OAuth client with application ID com.hyperosplus.ai and actual debug/release signing SHA-1. Google Identity AuthorizationClient requests gmail.readonly, gmail.send and calendar.events. Consent is provider-managed; access token RAM only. A China ROM without working Google Play services may be BLOCKED.
- Gmail restricted/sensitive scopes require Google approval/verification as applicable. Do not move Workspace data to DashScope unless provider and organization policies permit it. No background OAuth polling in this version.
- Test account identity, 10 inbox messages, full plain-text content or clearly labelled snippet, editable reply; verify thread and recipient, API acceptance and actual Sent folder. No attachments, HTML-only full parsing, reply-all or new-mail composer. Calendar uses primary account calendar and no invitations. Google revoke via account permissions; local disconnect clears memory.

## Microsoft
- Entra App registrations: public client, appropriate account types, Mobile and desktop applications (non-MSAL) custom redirect URI exactly com.hyperosplus.ai.ms:/oauth2redirect; no client secret. Copy Application (client) ID into app. For work/school Teams use organization-approved registration and delegated permissions.
- Mail/calendar scopes: User.Read, Mail.Read, Mail.Send, Calendars.ReadWrite. Teams separate sign-in scopes: User.Read, Chat.Read, ChatMessage.Send. Use tenant admin approval if required. Browser OAuth authorization code + PKCE/state via AppAuth. No refresh token stored; disconnect locally, revoke in My Apps / account settings.
- Test actual Outlook inbox, reply to one verified recipient, calendar default event, Teams chat list and selected chat members, read 10 messages, editable send. No channel messages, app-only access, persistent token or auto-send.
- Conditional Access requiring MSAL/broker/device compliance can block AppAuth; record BLOCKED, don't bypass. MSAL migration may be needed for enterprise deployment.

## A38–A41
A38 Google OAuth valid/invalid registration, deny/partial permissions, no Play Services, account display, disconnect, token expiration; verify secrets not logged.
A39 Microsoft OAuth PKCE/state, redirect config, denial, account type/tenant restrictions, expiry; separate Teams and Outlook sessions.
A40 Read mail, draft in selected language, preview exact account/target, cancel, confirmed API send, ambiguous recipient rejected, HTTP 401/403/429 and network uncertainty; no automatic retry. Confirm actual Sent folder/thread. Use synthetic mail. Teams send only to selected verified chat, no channel or auto-send.
A41 Cloud calendar account and confirmed dates, invalid interval, cancellation, actual provider calendar verification. Provider authorization required. No background polling or app-independent Zalo account API.

Docs: https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient
https://developers.google.com/workspace/gmail/api/guides/threads
https://learn.microsoft.com/en-us/entra/identity-platform/how-to-add-redirect-uri
https://learn.microsoft.com/en-us/graph/api/message-reply
https://learn.microsoft.com/en-us/graph/api/chat-post-messages
https://github.com/openid/AppAuth-Android
