# Call-aware VoceChat server image

This image builds the upstream VoceChat server **v0.5.41** and applies
`patches/v0.5.41-call-fcm.patch`. The patch recognizes existing Vocespace invite
messages and sends Android devices a high-priority, data-only FCM message so the
native app can display its incoming-call UI while the web view is backgrounded.
Web devices continue to receive the existing notification format.

The FCM service-account key remains configured on the server and is never copied
into this image or the Android application.

Coolify builds this Dockerfile from the repository's `docker-compose.yml`; the
server container continues to use the existing `vocechat-data` volume.
