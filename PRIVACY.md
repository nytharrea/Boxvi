# Boxvi Privacy Policy

This policy covers Boxvi 0.1.2 for Android and Android TV. Boxvi is an independent hobby project. TorBox operates the service you connect to.

## Your account and keys

Boxvi sends your API key directly to TorBox over HTTPS to sign you in, show your account and manage files. Most calls use an authorization header. Download requests also put the key in the request URL alongside file or transfer identifiers. Keep request logs, links and screenshots private.

Boxvi reads your email address and subscription details from TorBox to display your account. These details stay in session memory. Without Remember me, credentials are also held only for the session.

## Who receives account data?

In the reviewed code, Boxvi sends your TorBox API key only to TorBox. Boxvi receives your account email from TorBox and displays it locally. We found no code forwarding either value to the Boxvi developer, TMDB, GitHub, advertisers or analytics providers. Other services receive specific data when you use the features described below.

## Storage and deletion

With Remember me, Boxvi saves credentials on your device, including a poster key if configured. Android Keystore holds the encryption key. App-private preferences hold the credentials encrypted with AES-256-GCM and the initialization data.

Finish or stop active saves before signing out under Settings → TorBox account. Signing out clears the session and removes saved credentials. You can also choose Forget saved account at sign-in. If removal fails, clear Boxvi storage in Android settings. These steps do not revoke keys at the service. Replace exposed keys with the provider.

## Your library and activity

TorBox receives the links you submit, including magnets, web links and Usenet links, and the actions you request. Boxvi reads file names, sizes, identifiers, transfer status, account settings, feeds and notifications to display and manage your library. The transfers screen can refresh automatically. TorBox controls how long your remote records remain.

Library search filters loaded items on your device. Boxvi keeps library results, the basket and up to 12 recent playback entries in session memory until sign-out or process exit. Switching apps may leave the session running. Remove basket items individually or clear watch history under Settings → Device → Player & media.

Display, layout and refresh preferences can survive sign-out. Clear app storage to reset local preferences. Android may retain your launcher icon selection separately.

## Playback and downloads

Boxvi uses temporary TorBox links to request media from the file host or its delivery network. Anyone with a valid link may be able to access the file. The Android player uses the link for streaming. Boxvi uses it for foreground saves.

Your chosen Android storage provider receives the file name and contents. A cloud folder may upload them. Saved and partial files can remain after sign-out or uninstall. Delete them through the storage provider, which controls its own copies and retention.

## Optional posters and updates

When you enable TMDB posters, Boxvi sends a title, movie or TV category and your TMDB credential to TMDB. Image requests use the poster path on image.tmdb.org. The title can reveal what is in your library. Boxvi caches up to 32 posters in memory. Turning posters off clears that cache.

When you check for updates, Boxvi requests the latest public release from GitHub. Downloading an update contacts GitHub and its delivery hosts. Boxvi checks the package, version and signing certificate on your device. The installer receives the APK. A downloaded APK may remain in app cache until you or Android clear it.

## Network data and telemetry

Services you contact can see your IP address, request time and client information. Each provider sets its own retention periods. Opening the project on GitHub is a separate visit. Repository views and release download counts do not measure in-app activity.

A review of this version’s source and dependency lists found no dedicated advertising, usage analytics or crash reporting SDK. This review cannot establish what Android, device manufacturers or external services independently collect.

## Questions and reports

For a privacy concern, use private reporting at https://github.com/nytharrea/Boxvi/security/advisories/new if available. Otherwise request a private contact channel in a GitHub issue. Never post credentials, personal details, playback links or unredacted logs.
