# TorBox API coverage

114 operations on 103 paths. Boxvi uses 17 operations. 94 active operations are outside the current feature set. 3 are deprecated. All 62 account setting keys and base types match.

This is a static comparison against the [TorBox OpenAPI document](https://api.torbox.app/openapi.json). The table maps the requests in `core/src/lib.rs` and `core/src/services.rs`. A listed operation can have additional options that Boxvi does not expose.

The checker compares a maintained request inventory with the schema. It verifies methods, required query names, submitted field names and content types. It does not send credentials or prove live account behavior. The Usenet request model lists pause and resume, while its summary describes deletion only. Confirm those controls on a test account.

Use `python3 scripts/audit-api.py openapi.json --report docs/TORBOX-API.md` from the project root. Add `--atlas path/to/atlas.md` to compare all method and path headings.

| Method and path | Boxvi feature |
|---|---|
| `GET /` | Unused |
| `POST /v1/api/assistant/chat` | Unused |
| `GET /v1/api/assistant/conversations` | Unused |
| `DELETE /v1/api/assistant/conversations` | Unused |
| `GET /v1/api/assistant/conversations/{session_id}` | Unused |
| `DELETE /v1/api/assistant/conversations/{session_id}` | Unused |
| `GET /v1/api/assistant/usage` | Unused |
| `GET /v1/api/changelogs/json` | Unused |
| `GET /v1/api/changelogs/rss` | Unused |
| `GET /v1/api/downloads/mylist` | Combined library |
| `POST /v1/api/downloads/report` | Unused |
| `GET /v1/api/downloads/search` | Unused |
| `POST /v1/api/integration/1fichier` | Unused |
| `POST /v1/api/integration/dropbox` | Deprecated |
| `POST /v1/api/integration/gofile` | Unused |
| `POST /v1/api/integration/googledrive` | Unused |
| `GET /v1/api/integration/job/{job_id}` | Unused |
| `DELETE /v1/api/integration/job/{job_id}` | Unused |
| `GET /v1/api/integration/jobs` | Cloud job list |
| `GET /v1/api/integration/jobs/{hash}` | Unused |
| `POST /v1/api/integration/oauth/discord/linked_roles` | Unused |
| `GET /v1/api/integration/oauth/me` | Unused |
| `GET /v1/api/integration/oauth/{provider}` | Unused |
| `POST /v1/api/integration/oauth/{provider}/callback` | Unused |
| `GET /v1/api/integration/oauth/{provider}/callback` | Unused |
| `POST /v1/api/integration/oauth/{provider}/register` | Unused |
| `GET /v1/api/integration/oauth/{provider}/success` | Unused |
| `DELETE /v1/api/integration/oauth/{provider}/unregister` | Unused |
| `POST /v1/api/integration/onedrive` | Unused |
| `POST /v1/api/integration/pixeldrain` | Unused |
| `POST /v1/api/notifications/clear` | Unused |
| `POST /v1/api/notifications/clear/{id}` | Unused |
| `GET /v1/api/notifications/mynotifications` | Notifications |
| `GET /v1/api/notifications/rss` | Unused |
| `POST /v1/api/notifications/test` | Unused |
| `POST /v1/api/queued/controlqueued` | Unused |
| `GET /v1/api/queued/getqueued` | Unused |
| `POST /v1/api/rss/addrss` | Unused |
| `POST /v1/api/rss/controlrss` | Unused |
| `GET /v1/api/rss/getfeeditems` | Unused |
| `GET /v1/api/rss/getfeeds` | RSS feed list |
| `POST /v1/api/rss/modifyrss` | Unused |
| `GET /v1/api/speedtest` | Unused |
| `GET /v1/api/stats` | Unused |
| `GET /v1/api/stats/30days` | Unused |
| `GET /v1/api/stream/createstream` | Unused |
| `GET /v1/api/stream/getstreamdata` | Unused |
| `POST /v1/api/tags/controltag` | Unused |
| `PUT /v1/api/tags/edittag` | Unused |
| `GET /v1/api/tags/mytags` | Unused |
| `POST /v1/api/torrents/asynccreatetorrent` | Unused |
| `POST /v1/api/torrents/checkcached` | Unused |
| `GET /v1/api/torrents/checkcached` | Unused |
| `POST /v1/api/torrents/controlqueued` | Deprecated |
| `POST /v1/api/torrents/controltorrent` | Reannounce or resume |
| `POST /v1/api/torrents/createtorrent` | Add transfer |
| `PUT /v1/api/torrents/edittorrent` | Unused |
| `GET /v1/api/torrents/exportdata` | Unused |
| `GET /v1/api/torrents/getqueued` | Deprecated |
| `POST /v1/api/torrents/magnettofile` | Unused |
| `GET /v1/api/torrents/myitem` | Files |
| `GET /v1/api/torrents/mylist` | Unused |
| `GET /v1/api/torrents/requestdl` | Playback and saving |
| `POST /v1/api/torrents/requestdl/batch` | Unused |
| `GET /v1/api/torrents/requestdl/batch` | Unused |
| `GET /v1/api/torrents/torrentinfo` | Unused |
| `POST /v1/api/torrents/torrentinfo` | Unused |
| `POST /v1/api/usenet/asynccreateusenetdownload` | Unused |
| `POST /v1/api/usenet/checkcached` | Unused |
| `GET /v1/api/usenet/checkcached` | Unused |
| `POST /v1/api/usenet/controlusenetdownload` | Pause or resume |
| `POST /v1/api/usenet/createusenetdownload` | Add transfer |
| `PUT /v1/api/usenet/editusenetdownload` | Unused |
| `GET /v1/api/usenet/myitem` | Files |
| `GET /v1/api/usenet/mylist` | Unused |
| `GET /v1/api/usenet/provider/account` | Unused |
| `POST /v1/api/usenet/provider/account/resetpw` | Unused |
| `GET /v1/api/usenet/provider/connection` | Unused |
| `GET /v1/api/usenet/requestdl` | Playback and saving |
| `POST /v1/api/usenet/requestdl/batch` | Unused |
| `GET /v1/api/usenet/requestdl/batch` | Unused |
| `POST /v1/api/user/addreferral` | Unused |
| `GET /v1/api/user/auth/device/start` | Unused |
| `POST /v1/api/user/auth/device/token` | Unused |
| `DELETE /v1/api/user/deleteme` | Unused |
| `GET /v1/api/user/getconfirmation` | Unused |
| `GET /v1/api/user/me` | Account and preferences |
| `GET /v1/api/user/referraldata` | Unused |
| `POST /v1/api/user/refreshtoken` | Unused |
| `PUT /v1/api/user/settings/editsettings` | Save account settings |
| `GET /v1/api/user/stats` | Unused |
| `GET /v1/api/user/subscriptions` | Unused |
| `GET /v1/api/user/transaction/pdf` | Unused |
| `GET /v1/api/user/transactions` | Unused |
| `GET /v1/api/vendors/account` | Unused |
| `GET /v1/api/vendors/getaccount` | Unused |
| `GET /v1/api/vendors/getaccounts` | Unused |
| `PATCH /v1/api/vendors/refresh` | Unused |
| `POST /v1/api/vendors/register` | Unused |
| `POST /v1/api/vendors/registeruser` | Unused |
| `DELETE /v1/api/vendors/removeuser` | Unused |
| `PUT /v1/api/vendors/updateaccount` | Unused |
| `POST /v1/api/webdl/asynccreatewebdownload` | Unused |
| `POST /v1/api/webdl/checkcached` | Unused |
| `GET /v1/api/webdl/checkcached` | Unused |
| `POST /v1/api/webdl/controlwebdownload` | Unused |
| `POST /v1/api/webdl/createwebdownload` | Add transfer |
| `PUT /v1/api/webdl/editwebdownload` | Unused |
| `GET /v1/api/webdl/hosters` | Unused |
| `GET /v1/api/webdl/myitem` | Files |
| `GET /v1/api/webdl/mylist` | Unused |
| `GET /v1/api/webdl/requestdl` | Playback and saving |
| `POST /v1/api/webdl/requestdl/batch` | Unused |
| `GET /v1/api/webdl/requestdl/batch` | Unused |
