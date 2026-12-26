# TorBox API coverage

114 operations on 103 paths. Boxvi uses 17 operations. 94 active operations are outside the current feature set. 3 are deprecated. All 62 account setting keys and base types match. Checked fields used in 11 GET responses.

[Boxvi için eksik işlemler ve öncelikler](TORBOX-ONCELIKLER-TR.md)

OpenAPI SHA-256 `d224b4d715e24a737e7c319d327e70d20fd8804ceba100143f65e35b309476a8`

This is a static comparison against the [TorBox OpenAPI document](https://api.torbox.app/openapi.json). The table maps the requests in `core/src/lib.rs` and `core/src/services.rs`. A listed operation can have additional options that Boxvi does not expose.

The checker compares a maintained request inventory with the schema. It verifies methods, required query names, submitted field names, content types and selected HTTP 200 response fields. It does not send credentials or prove live account behavior. The Usenet request model lists pause and resume, while its summary describes deletion only. Confirm those controls on a test account.

Use `python3 scripts/audit-api.py openapi.json --report docs/TORBOX-API.md` from the project root. Add `--atlas path/to/atlas.md` to compare all method and path headings.

| Method and path | Boxvi feature |
|---|---|
| [`GET /`](https://api.torbox.app/docs#/General/get_up_status) | Unused |
| [`POST /v1/api/assistant/chat`](https://api.torbox.app/docs#/Assistant/chat_with_assistant) | Unused |
| [`GET /v1/api/assistant/conversations`](https://api.torbox.app/docs#/Assistant/list_assistant_conversations) | Unused |
| [`DELETE /v1/api/assistant/conversations`](https://api.torbox.app/docs#/Assistant/delete_assistant_conversations) | Unused |
| [`GET /v1/api/assistant/conversations/{session_id}`](https://api.torbox.app/docs#/Assistant/read_assistant_conversation) | Unused |
| [`DELETE /v1/api/assistant/conversations/{session_id}`](https://api.torbox.app/docs#/Assistant/delete_assistant_conversation) | Unused |
| [`GET /v1/api/assistant/usage`](https://api.torbox.app/docs#/Assistant/get_assistant_usage) | Unused |
| [`GET /v1/api/changelogs/json`](https://api.torbox.app/docs#/General/get_changelogs_json) | Unused |
| [`GET /v1/api/changelogs/rss`](https://api.torbox.app/docs#/General/get_changelogs_rss_feed) | Unused |
| [`GET /v1/api/downloads/mylist`](https://api.torbox.app/docs#/Downloads/get_download_list) | Combined library |
| [`POST /v1/api/downloads/report`](https://api.torbox.app/docs#/Downloads/report_download) | Unused |
| [`GET /v1/api/downloads/search`](https://api.torbox.app/docs#/Downloads/search_downloads) | Unused |
| [`POST /v1/api/integration/1fichier`](https://api.torbox.app/docs#/Integrations/upload_to_1fichier) | Unused |
| [`POST /v1/api/integration/dropbox`](https://api.torbox.app/docs#/Integrations/upload_to_dropbox) | Deprecated |
| [`POST /v1/api/integration/gofile`](https://api.torbox.app/docs#/Integrations/upload_to_gofile) | Unused |
| [`POST /v1/api/integration/googledrive`](https://api.torbox.app/docs#/Integrations/upload_to_google_drive) | Unused |
| [`GET /v1/api/integration/job/{job_id}`](https://api.torbox.app/docs#/Integrations/get_specific_job) | Unused |
| [`DELETE /v1/api/integration/job/{job_id}`](https://api.torbox.app/docs#/Integrations/cancel_specific_job) | Unused |
| [`GET /v1/api/integration/jobs`](https://api.torbox.app/docs#/Integrations/get_all_jobs) | Cloud job list |
| [`GET /v1/api/integration/jobs/{hash}`](https://api.torbox.app/docs#/Integrations/get_all_jobs_by_hash) | Unused |
| [`POST /v1/api/integration/oauth/discord/linked_roles`](https://api.torbox.app/docs#/Integrations/link_discord_roles) | Unused |
| [`GET /v1/api/integration/oauth/me`](https://api.torbox.app/docs#/Integrations/get_oauth_integrations) | Unused |
| [`GET /v1/api/integration/oauth/{provider}`](https://api.torbox.app/docs#/Integrations/authenticate_oauth) | Unused |
| [`POST /v1/api/integration/oauth/{provider}/callback`](https://api.torbox.app/docs#/Integrations/oauth_callback_post) | Unused |
| [`GET /v1/api/integration/oauth/{provider}/callback`](https://api.torbox.app/docs#/Integrations/oauth_callback_get) | Unused |
| [`POST /v1/api/integration/oauth/{provider}/register`](https://api.torbox.app/docs#/Integrations/register_oauth_link) | Unused |
| [`GET /v1/api/integration/oauth/{provider}/success`](https://api.torbox.app/docs#/Integrations/oauth_success) | Unused |
| [`DELETE /v1/api/integration/oauth/{provider}/unregister`](https://api.torbox.app/docs#/Integrations/unregister_oauth_link) | Unused |
| [`POST /v1/api/integration/onedrive`](https://api.torbox.app/docs#/Integrations/upload_to_onedrive) | Unused |
| [`POST /v1/api/integration/pixeldrain`](https://api.torbox.app/docs#/Integrations/upload_to_pixeldrain) | Unused |
| [`POST /v1/api/notifications/clear`](https://api.torbox.app/docs#/Notifications/clear_all_notifications) | Unused |
| [`POST /v1/api/notifications/clear/{id}`](https://api.torbox.app/docs#/Notifications/clear_single_notification) | Unused |
| [`GET /v1/api/notifications/mynotifications`](https://api.torbox.app/docs#/Notifications/get_notification_feed) | Notifications |
| [`GET /v1/api/notifications/rss`](https://api.torbox.app/docs#/Notifications/get_rss_notification_feed) | Unused |
| [`POST /v1/api/notifications/test`](https://api.torbox.app/docs#/Notifications/send_test_notification) | Unused |
| [`POST /v1/api/queued/controlqueued`](https://api.torbox.app/docs#/Queued/control_queued_downloads) | Unused |
| [`GET /v1/api/queued/getqueued`](https://api.torbox.app/docs#/Queued/get_queued_downloads) | Unused |
| [`POST /v1/api/rss/addrss`](https://api.torbox.app/docs#/RSS%20Feeds/add_rss_feed) | Unused |
| [`POST /v1/api/rss/controlrss`](https://api.torbox.app/docs#/RSS%20Feeds/control_rss_feed) | Unused |
| [`GET /v1/api/rss/getfeeditems`](https://api.torbox.app/docs#/RSS%20Feeds/get_rss_feed_items) | Unused |
| [`GET /v1/api/rss/getfeeds`](https://api.torbox.app/docs#/RSS%20Feeds/get_user_rss_feeds) | RSS feed list |
| [`POST /v1/api/rss/modifyrss`](https://api.torbox.app/docs#/RSS%20Feeds/edit_rss_feed) | Unused |
| [`GET /v1/api/speedtest`](https://api.torbox.app/docs#/General/get_speedtest_files) | Unused |
| [`GET /v1/api/stats`](https://api.torbox.app/docs#/General/get_stats) | Unused |
| [`GET /v1/api/stats/30days`](https://api.torbox.app/docs#/General/get_30_day_stats) | Unused |
| [`GET /v1/api/stream/createstream`](https://api.torbox.app/docs#/Stream/create_stream) | Unused |
| [`GET /v1/api/stream/getstreamdata`](https://api.torbox.app/docs#/Stream/get_stream_data) | Unused |
| [`POST /v1/api/tags/controltag`](https://api.torbox.app/docs#/Tags/control_tag) | Unused |
| [`PUT /v1/api/tags/edittag`](https://api.torbox.app/docs#/Tags/edit_tag) | Unused |
| [`GET /v1/api/tags/mytags`](https://api.torbox.app/docs#/Tags/get_tags) | Unused |
| [`POST /v1/api/torrents/asynccreatetorrent`](https://api.torbox.app/docs#/Torrents/async_create_torrent) | Unused |
| [`POST /v1/api/torrents/checkcached`](https://api.torbox.app/docs#/Torrents/get_torrent_cached_availability_batch) | Unused |
| [`GET /v1/api/torrents/checkcached`](https://api.torbox.app/docs#/Torrents/get_torrent_cached_availability) | Unused |
| [`POST /v1/api/torrents/controlqueued`](https://api.torbox.app/docs#/Torrents/control_queued_torrents) | Deprecated |
| [`POST /v1/api/torrents/controltorrent`](https://api.torbox.app/docs#/Torrents/control_torrent) | Reannounce or resume |
| [`POST /v1/api/torrents/createtorrent`](https://api.torbox.app/docs#/Torrents/create_torrent) | Add transfer |
| [`PUT /v1/api/torrents/edittorrent`](https://api.torbox.app/docs#/Torrents/edit_torrent_item) | Unused |
| [`GET /v1/api/torrents/exportdata`](https://api.torbox.app/docs#/Torrents/export_torrent_data) | Unused |
| [`GET /v1/api/torrents/getqueued`](https://api.torbox.app/docs#/Torrents/get_queued_torrents) | Deprecated |
| [`POST /v1/api/torrents/magnettofile`](https://api.torbox.app/docs#/Torrents/magnet_to_file) | Unused |
| [`GET /v1/api/torrents/myitem`](https://api.torbox.app/docs#/Torrents/get_torrent) | Files |
| [`GET /v1/api/torrents/mylist`](https://api.torbox.app/docs#/Torrents/get_torrent_list) | Unused |
| [`GET /v1/api/torrents/requestdl`](https://api.torbox.app/docs#/Torrents/request_torrent_download_link) | Playback and saving |
| [`POST /v1/api/torrents/requestdl/batch`](https://api.torbox.app/docs#/Torrents/request_torrent_download_links_post) | Unused |
| [`GET /v1/api/torrents/requestdl/batch`](https://api.torbox.app/docs#/Torrents/request_torrent_download_links_get) | Unused |
| [`GET /v1/api/torrents/torrentinfo`](https://api.torbox.app/docs#/Torrents/get_torrent_info) | Unused |
| [`POST /v1/api/torrents/torrentinfo`](https://api.torbox.app/docs#/Torrents/get_torrent_info_from_file) | Unused |
| [`POST /v1/api/usenet/asynccreateusenetdownload`](https://api.torbox.app/docs#/Usenet/async_create_usenet_download) | Unused |
| [`POST /v1/api/usenet/checkcached`](https://api.torbox.app/docs#/Usenet/get_usenet_cached_availability_batch) | Unused |
| [`GET /v1/api/usenet/checkcached`](https://api.torbox.app/docs#/Usenet/get_usenet_cached_availability) | Unused |
| [`POST /v1/api/usenet/controlusenetdownload`](https://api.torbox.app/docs#/Usenet/control_usenet_download) | Pause or resume |
| [`POST /v1/api/usenet/createusenetdownload`](https://api.torbox.app/docs#/Usenet/create_usenet_download) | Add transfer |
| [`PUT /v1/api/usenet/editusenetdownload`](https://api.torbox.app/docs#/Usenet/edit_usenet_item) | Unused |
| [`GET /v1/api/usenet/myitem`](https://api.torbox.app/docs#/Usenet/get_usenet_download) | Files |
| [`GET /v1/api/usenet/mylist`](https://api.torbox.app/docs#/Usenet/get_usenet_list) | Unused |
| [`GET /v1/api/usenet/provider/account`](https://api.torbox.app/docs#/Usenet/get_news_server_account) | Unused |
| [`POST /v1/api/usenet/provider/account/resetpw`](https://api.torbox.app/docs#/Usenet/reset_news_server_account_password) | Unused |
| [`GET /v1/api/usenet/provider/connection`](https://api.torbox.app/docs#/Usenet/get_news_server_connection_information) | Unused |
| [`GET /v1/api/usenet/requestdl`](https://api.torbox.app/docs#/Usenet/request_usenet_download_link) | Playback and saving |
| [`POST /v1/api/usenet/requestdl/batch`](https://api.torbox.app/docs#/Usenet/request_usenet_download_links_post) | Unused |
| [`GET /v1/api/usenet/requestdl/batch`](https://api.torbox.app/docs#/Usenet/request_usenet_download_links_get) | Unused |
| [`POST /v1/api/user/addreferral`](https://api.torbox.app/docs#/User/add_referral_to_account) | Unused |
| [`GET /v1/api/user/auth/device/start`](https://api.torbox.app/docs#/User/start_device_code_authorization_process) | Unused |
| [`POST /v1/api/user/auth/device/token`](https://api.torbox.app/docs#/User/get_token_from_device_code_process) | Unused |
| [`DELETE /v1/api/user/deleteme`](https://api.torbox.app/docs#/User/delete_account) | Unused |
| [`GET /v1/api/user/getconfirmation`](https://api.torbox.app/docs#/User/get_confirmation_code) | Unused |
| [`GET /v1/api/user/me`](https://api.torbox.app/docs#/User/get_user_data) | Account and preferences |
| [`GET /v1/api/user/referraldata`](https://api.torbox.app/docs#/User/get_referral_data) | Unused |
| [`POST /v1/api/user/refreshtoken`](https://api.torbox.app/docs#/User/refresh_api_token) | Unused |
| [`PUT /v1/api/user/settings/editsettings`](https://api.torbox.app/docs#/User/edit_user_settings) | Save account settings |
| [`GET /v1/api/user/stats`](https://api.torbox.app/docs#/User/get_user_stats) | Unused |
| [`GET /v1/api/user/subscriptions`](https://api.torbox.app/docs#/User/get_subscriptions) | Unused |
| [`GET /v1/api/user/transaction/pdf`](https://api.torbox.app/docs#/User/get_transaction_pdf) | Unused |
| [`GET /v1/api/user/transactions`](https://api.torbox.app/docs#/User/get_transactions) | Unused |
| [`GET /v1/api/vendors/account`](https://api.torbox.app/docs#/Vendors/get_vendor_account) | Unused |
| [`GET /v1/api/vendors/getaccount`](https://api.torbox.app/docs#/Vendors/get_vendor_user) | Unused |
| [`GET /v1/api/vendors/getaccounts`](https://api.torbox.app/docs#/Vendors/get_vendor_users) | Unused |
| [`PATCH /v1/api/vendors/refresh`](https://api.torbox.app/docs#/Vendors/refresh_vendor_users) | Unused |
| [`POST /v1/api/vendors/register`](https://api.torbox.app/docs#/Vendors/register_vendor) | Unused |
| [`POST /v1/api/vendors/registeruser`](https://api.torbox.app/docs#/Vendors/register_vendor_user) | Unused |
| [`DELETE /v1/api/vendors/removeuser`](https://api.torbox.app/docs#/Vendors/remove_vendor_user) | Unused |
| [`PUT /v1/api/vendors/updateaccount`](https://api.torbox.app/docs#/Vendors/update_vendor_account) | Unused |
| [`POST /v1/api/webdl/asynccreatewebdownload`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/async_create_web_download) | Unused |
| [`POST /v1/api/webdl/checkcached`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_web_download_cached_availability_batch) | Unused |
| [`GET /v1/api/webdl/checkcached`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_web_download_cached_availability) | Unused |
| [`POST /v1/api/webdl/controlwebdownload`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/control_web_download) | Unused |
| [`POST /v1/api/webdl/createwebdownload`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/create_web_download) | Add transfer |
| [`PUT /v1/api/webdl/editwebdownload`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/edit_web_download_item) | Unused |
| [`GET /v1/api/webdl/hosters`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_hoster_list) | Unused |
| [`GET /v1/api/webdl/myitem`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_web_download) | Files |
| [`GET /v1/api/webdl/mylist`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/get_web_download_list) | Unused |
| [`GET /v1/api/webdl/requestdl`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/request_web_download_link) | Playback and saving |
| [`POST /v1/api/webdl/requestdl/batch`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/request_web_download_links_post) | Unused |
| [`GET /v1/api/webdl/requestdl/batch`](https://api.torbox.app/docs#/Web%20Downloads%20%28Debrid%29/request_web_download_links_get) | Unused |
