# Freeofy project instructions

## Finishing an update

For work requested by the owner in this checkout, automatically commit and push
each completed Freeofy update unless the user asks to keep it local. This applies
to code, documentation and project changes. Do not wait for a separate push request.
For changes to an app, also publish the updated downloads for every affected
platform on GitHub Releases as part of finishing the work. The owner has given
standing approval for these releases. Do not wait for a separate release request.
Documentation-only changes need a commit and push without a binary release.

1. Check the working tree, branch and remote first. Preserve unrelated edits.
   The owner's repository is https://github.com/CryptoExplo/Freeofy.git.
   Do not redirect a fork or a different remote to this account.
2. Run relevant checks. For app changes build and test as described in README.md.
   A fresh installation must start empty. Keep songs, library exports, user data,
   credentials and signing keys out of both the repository and the installable app.
   Synthetic fixtures belong in test source sets only.
3. Review the diff, stage only intended files and check the staged changes.
   Commit with a descriptive message and push the current branch to its matching
   branch on origin. Never force-push. Verify the remote commit ID.
4. Report the checks and link the pushed commit. If authentication, conflicts
   or a failed check block publication, preserve the work and explain the blocker.

## Desktop releases

For desktop updates publish both Windows and Linux. Increment the version in
`desktop/package.json` and its lockfile. Follow `desktop/README.md` to test and
build both packages, then push a new `desktop-v<version>` tag at the tested
commit. Never move or replace a published tag. The desktop workflow publishes
the archives and checksums with `--latest=false` to preserve the Android link.

Update desktop/release-notes.txt before packaging. Wait for the release workflow
and download both public archives, Freeofy-Setup.exe, Freeofy.AppImage and
Freeofy-Desktop-SHA256SUMS.txt to one folder. Check all four SHA-256 values.
Run `tools/desktop-feed.ps1 -Directory <folder>` with the existing release key.
The signing script also updates the README links. Commit and push both files
after verification. Check the Download buttons workflow on main and verify
that only the current desktop release has Windows and Linux buttons.
Verify the public feed with desktop/updates.cjs. Include installer and archive
links in the final response. Never regenerate the key for routine releases.

## Android releases

Keep the latest public Android download named `Freeofy.apk` on GitHub Releases.
For a versioned app release, increment the version code and version name, update
the changelog and metadata, and tag the matching source as `v<versionName>`.
Verify the production signing certificate against the previous public release,
the package ID, version and APK contents before publishing. Include the matching
source link and SHA-256 digest. Never replace a published tag or substitute a
debug, unsigned or test APK. Check that the public download works. Keep the
first paragraph of Android release notes plain for the app. Confirm the
Download buttons workflow moved the Android button to the latest release.
Run it manually on main if publication did not trigger it.

Freeofy's own code uses AGPL-3.0-only. Keep third-party licenses and notices intact.
