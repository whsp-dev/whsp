// Where the project lives and its licence, as the site names them (LICENSE at the repository's root, README.md's Licence).
export const REPO = 'https://github.com/whsp-dev/whsp';
export const LICENCE_URL = `${REPO}/blob/main/LICENSE`;
/** The licence's name, a proper name the site never translates. */
export const LICENCE = 'PolyForm Strict';

/** whsp's version (gradle.properties, whsp.version, baked in at build time): the release the install steps download. */
export const VERSION: string = __WHSP_VERSION__;
/** The release files: the CLI's archives, the Android APK and SHA256SUMS. */
export const RELEASES = `${REPO}/releases`;
export const RELEASE_FILES = `${RELEASES}/download/v${VERSION}`;
/** The Homebrew formula, in the tap whsp-dev/homebrew-whsp. */
export const BREW_INSTALL = 'brew install whsp-dev/whsp/whsp';
/** The Android app on Google Play. */
export const PLAY_STORE = 'https://play.google.com/store/apps/details?id=dev.whsp.app';
/** The iPhone and iPad app on the App Store. */
export const APP_STORE = 'https://apps.apple.com/app/id6843646378';
