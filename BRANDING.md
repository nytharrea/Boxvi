# Boxvi artwork

The reserved artwork consists of the Boxvi wordmark and the two official Boxvi and Cloud logos, including their depictions in launcher icons, the TV banner, screenshots and the README header. This reservation concerns the logo artwork only. UI code, icon-loading code, general interface design and ordinary controls remain under the software license where owned by the project.

Copyright holders reserve rights in the original logos. You may reproduce them with the source for forks, local builds and contributions, in unchanged official releases, and for truthful project documentation. For independent modified releases, use your own branding unless you have written permission. See [the name and logo policy](TRADEMARK.md).

## Rebranding a fork

- Update the launcher labels and displayed name. Review the icons under `common/res/drawable/{boxvi,cloud,banner}.xml` and `common/res/mipmap-anydpi-v26/`.
- Update promotional images in `docs/images/` that show the original brand.
- For a separately distributed app, choose your own application IDs, signing certificate, GitHub release source and updater pin. Review `core/src/updater.rs`, `core/src/services.rs`, Android resources, and the release scripts. Keep the original software credit and GPL notices.
- Third-party names and marks belong to their respective owners.
