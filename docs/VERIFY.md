# Verify a TypeDot download

Download the APK or ZIP and [SHA256SUMS.txt](https://github.com/AnonAmit/TypeDot/releases/download/v0.1.6-beta.1/SHA256SUMS.txt) from the [same release](https://github.com/AnonAmit/TypeDot/releases/tag/v0.1.6-beta.1). The ZIP contains one APK. GitHub’s automatic source archives contain project files and cannot be installed on Android.

## Check the file

Compare the full 64-character hash of the file you downloaded with the matching line in `SHA256SUMS.txt`. Stop if it differs. In a terminal in the download folder, use the command for your platform. Replace the filename with the ZIP name if needed.

| System | Command |
| --- | --- |
| Linux | `sha256sum TypeDot-0.1.6-beta.1.apk` |
| macOS | `shasum -a 256 TypeDot-0.1.6-beta.1.apk` |
| Windows PowerShell | `Get-FileHash -Algorithm SHA256 .\TypeDot-0.1.6-beta.1.apk` |

## Check the signing certificate

With Android SDK Build Tools on your path, verify the APK signature and compare the SHA-256 digest of the signing certificate with the value below.

```sh
apksigner verify --verbose --print-certs TypeDot-0.1.6-beta.1.apk
```

| Property | Expected value |
| --- | --- |
| Package ID | `com.autokeyboard.app` |
| Version | `0.1.6-beta.1` (7) |
| Test certificate SHA-256 | `0f044183e3c8cc8566fb632b82542ebd32234b85fc097dc043a75b4ecb2693fb` |

The file hashes change with each build. The certificate fingerprint matches the earlier TypeDot 0.1.5 evaluation build. This beta uses a release build with debugging disabled, signed with the existing Android test identity for upgrade compatibility. A future production signing identity may require a separate installation. A matching checksum only verifies the file against the published bytes. It does not establish the safety of a keyboard.

[Installation guide](USER_GUIDE.md#installation) · [Privacy policy](PRIVACY.md)
