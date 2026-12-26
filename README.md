<p align="center">
  <img src="docs/images/readme/cover.png" alt="Boxvi · TorBox for Android" width="100%">
</p>

<!-- badges -->
<p align="center">
  <a href="https://github.com/nytharrea/Boxvi/releases/download/v0.1.1/Boxvi-v0.1.1-Mobile.apk"><img src="docs/images/readme/mobile.svg" height="34" title="APK  ↓  14.1 MB" alt="Download Android APK"></a> <a href="https://github.com/nytharrea/Boxvi/releases/download/v0.1.1/Boxvi-v0.1.1-TV.apk"><img src="docs/images/readme/tv.svg" height="34" title="APK  ↓  14.1 MB" alt="Download TV APK"></a><br>
  <a href="https://github.com/nytharrea/Boxvi/releases/latest"><img src="docs/images/readme/latest.svg" height="34" title="latest" alt="v0.1.1"></a> <a href="https://github.com/nytharrea/Boxvi/attestations"><img src="docs/images/readme/provenance.svg" height="34" title="provenance" alt="Attested"></a><br>
  <a href="https://github.com/nytharrea/Boxvi/releases"><img src="docs/images/readme/downloads.svg" height="34" title="downloads" alt="Release asset downloads"></a> <img src="docs/images/readme/views.svg" height="34" title="Repository views over 14 days" alt="Repository views over 14 days">
</p>
<!-- end badges -->

<p align="center"><strong>From a magnet link to movie night.</strong><br>Browse, play and save your TorBox files on your phone, tablet or TV.</p>

> **Boxvi is an independent hobby project.** It is not an official TorBox.app product. TorBox does not develop, sponsor or endorse Boxvi.

[Privacy Policy](PRIVACY.md) · Read offline in **Settings → Device → Privacy Policy**.

### Phones & tablets

<p align="center">
  <a href="docs/images/readme/mobile/connect.png"><img src="docs/images/readme/mobile/connect.png" alt="Android · Connect with a TorBox API key" width="31%"></a>
  <a href="docs/images/readme/mobile/library.png"><img src="docs/images/readme/mobile/library.png" alt="Android · Poster grid and Continue watching" width="31%"></a>
  <a href="docs/images/readme/mobile/torrent.png"><img src="docs/images/readme/mobile/torrent.png" alt="Android · Add a torrent with a magnet link" width="31%"></a>
</p>

<p align="center">
  <a href="docs/images/readme/mobile/activity.png"><img src="docs/images/readme/mobile/activity.png" alt="Android · Transfer progress and download speed" width="31%"></a>
  <a href="docs/images/readme/mobile/play.png"><img src="docs/images/readme/mobile/play.png" alt="Android · Player with an illustrative still" width="31%"></a>
  <a href="docs/images/readme/mobile/settings.png"><img src="docs/images/readme/mobile/settings.png" alt="Android · TorBox account and settings categories" width="31%"></a>
</p>

### Android TV

<p align="center">
  <a href="docs/images/readme/tv/connect.png"><img src="docs/images/readme/tv/connect.png" alt="Android TV · Connect with a TorBox API key" width="48%"></a>
  <a href="docs/images/readme/tv/library.png"><img src="docs/images/readme/tv/library.png" alt="Android TV · Poster grid and Continue watching" width="48%"></a>
</p>

<p align="center">
  <a href="docs/images/readme/tv/torrent.png"><img src="docs/images/readme/tv/torrent.png" alt="Android TV · Add a torrent with a magnet link" width="48%"></a>
  <a href="docs/images/readme/tv/activity.png"><img src="docs/images/readme/tv/activity.png" alt="Android TV · Transfer progress and download speed" width="48%"></a>
</p>

<p align="center">
  <a href="docs/images/readme/tv/play.png"><img src="docs/images/readme/tv/play.png" alt="Android TV · Player with an illustrative still" width="48%"></a>
  <a href="docs/images/readme/tv/settings.png"><img src="docs/images/readme/tv/settings.png" alt="Android TV · TorBox account and settings categories" width="48%"></a>
</p>

<p align="center"><sub>Open any screen to see it full size. These Compose previews use sample files and accounts. The player shows an illustrative still.</sub></p>

<a name="install"></a>

## <img src="docs/images/readme/setup.png" width="26" alt="" align="middle"> Get started

1. Open [**Releases**](https://github.com/nytharrea/Boxvi/releases) and expand **Assets**. Choose **Mobile.apk** for a phone or tablet, or **TV.apk** for Android TV.
2. Install the APK on a device running Android 8 or newer.
3. Copy your API key from [TorBox settings](https://torbox.app/settings) and select **Connect to TorBox**. Leave **Remember me** off on shared devices.

[Check the APKs](BUILD.md) · [GitHub attestations](https://github.com/nytharrea/Boxvi/attestations)

You’ll need your own TorBox account. Boxvi comes without media. Only add files you have permission to access.

### Signing certificate · SHA-256

Both the Android and Android TV APKs use the same signing certificate. Compare the signer certificate fingerprint shown by your APK verifier with this value.

```text
5438d8279614b72cb452570e8132b8a690e50a2f172be9c99ffe72b3a7907024
```

Each APK also has its own file checksum in [SHA256SUMS](https://github.com/nytharrea/Boxvi/releases/latest/download/SHA256SUMS).

## <img src="docs/images/readme/explore.png" width="26" alt="" align="middle"> A tour of Boxvi

<img src="docs/images/readme/add-icon.svg" width="23" align="middle" alt=""> **Add a transfer.** In Library, select **+**, choose **Torrent**, **Web** or **Usenet**, paste a magnet link, a web address or an NZB link and select **Add transfer**. Follow it in **Activity**.

<img src="docs/images/readme/play-icon.svg" width="23" align="middle" alt=""> **Choose what to watch.** Open a ready item and select **Play** next to the video. **Continue watching** remembers your place during this session. Use **+ Basket** to set a file aside.

<img src="docs/images/readme/save-icon.svg" width="23" align="middle" alt=""> **Take a file with you.** Select **Save** and choose a location. Track progress in **Activity → Device**. Keep Boxvi open until the transfer finishes.

<img src="docs/images/readme/refresh-icon.svg" width="23" align="middle" alt=""> **Refresh your view.** Pull down at the top of a list on your phone or tablet. On TV, use the remote’s **Menu** button. If your remote has no Menu button, select **Settings → Device → Refresh library**.

## <img src="docs/images/readme/support.png" width="26" alt="" align="middle"> Help

<details>
<summary><strong>Why can’t I find a file?</strong></summary>

Search covers loaded files. Clear the search, choose **All** and select **Load more** at the bottom of your library. Then search again.

</details>

<details>
<summary><strong>Where can I change the look and posters?</strong></summary>

After signing in, go to **Settings → Device → Appearance** to change the app icon, poster grid or theme. Select **AMOLED** for a pure black background. Boxvi draws covers locally by default. Adding a TMDB key under **Player &amp; media** sends titles to TMDB to look up posters.

</details>

<details>
<summary><strong>Can I take screenshots?</strong></summary>

Yes. You can capture your library, activity and playback. Boxvi keeps sign-in, link entry and key forms private. Check for personal details before sharing a screenshot.

</details>

<details>
<summary><strong>Where do I check for updates or sign out?</strong></summary>

Open **Settings → TorBox account**. Select **Check for updates** to look for a release, or **Sign out** to remove saved keys and clear this session’s basket and watch history.

</details>

<details>
<summary><strong>What if playback or a download stops?</strong></summary>

Boxvi uses Android VideoView. MKV playback and codec support depend on your device. Keep Boxvi open while saving. Interrupted downloads cannot resume. Search covers loaded items only. Watch history and the basket last for the current session. Try saving the file and opening it with a compatible player. If a download stops, remove the partial copy before trying again.

</details>

---

[Report an issue](https://github.com/nytharrea/Boxvi/issues) · [Security](SECURITY.md) · [Contribute](CONTRIBUTING.md) · [Build](BUILD.md) · [API coverage](docs/TORBOX-API.md)

<sub>© Boxvi contributors. Released under the <a href="LICENSE">GNU GPL v3 only</a>, without warranty. Forks are welcome. Please follow the <a href="TRADEMARK.md">name and logo policy</a>.</sub>

<sub>This product uses the TMDB API but is not endorsed or certified by TMDB.</sub>
