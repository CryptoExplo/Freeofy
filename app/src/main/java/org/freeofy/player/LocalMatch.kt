// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

data class LocalMatch(val job: Transfer, val asset: Asset)

// Only suggest unambiguous recordings. The user reviews the paths before
// linking. Keep separate track identities even when they share a file.
internal fun localMatches(batch: List<Transfer>, saved: List<Track>, files: Map<String, Asset>,
                          root: String): List<LocalMatch> {
    fun key(title: String, artist: String) = title.trim().lowercase() to artist.trim().lowercase()
    val candidates = saved.filterNot { it.video }.groupBy { key(it.name, it.by) }
    return batch.mapNotNull { job ->
        if (!job.needsVerification || job.batch == null || job.target == null || job.video ||
            job.title.isBlank() || job.artist.isBlank() || job.provisional != null) return@mapNotNull null
        val asset = candidates[key(job.title, job.artist)].orEmpty().mapNotNull { files[it.asset] }
            .filter { it.present && it.root == root && it.size > 0 && it.duration > 0 }
            .distinctBy { it.id }.singleOrNull() ?: return@mapNotNull null
        LocalMatch(job, asset)
    }
}
