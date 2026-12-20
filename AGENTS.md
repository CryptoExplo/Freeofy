# Freeofy project instructions

## Finishing an update

For work requested by the owner in this checkout, automatically commit and push
each completed Freeofy update unless the user asks to keep it local. This applies
to code, documentation and project changes. Do not wait for a separate push request.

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

## Android releases

Keep the latest public Android download named `Freeofy.apk` on GitHub Releases.
For a versioned app release, increment the version code and version name, update
the changelog and metadata, and tag the matching source as `v<versionName>`.
Verify the production signing certificate against the previous public release,
the package ID, version and APK contents before publishing. Include the matching
source link and SHA-256 digest. Never replace a published tag or substitute a
debug, unsigned or test APK. Check that the public download works.

Freeofy's own code uses AGPL-3.0-only. Keep third-party licenses and notices intact.
