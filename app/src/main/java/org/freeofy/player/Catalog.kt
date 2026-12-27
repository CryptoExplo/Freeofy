// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

fun uuid() = UUID.randomUUID().toString()
val Context.settings by preferencesDataStore("settings")
val folderKey = stringPreferencesKey("library")
val wifiKey = booleanPreferencesKey("wifi")
val pendingKey = stringPreferencesKey("pending")
val alternativeKey = booleanPreferencesKey("tryMatchingAlternative")
val manualMatchKey = stringSetPreferencesKey("manuallySelectedImports")
val largeImportKey = booleanPreferencesKey("largeImport")
val cooldownKey = longPreferencesKey("providerRetryAt")
val slotsKey = intPreferencesKey("importParallelism")

@Entity
data class Track(
    @PrimaryKey val id: String = uuid(), val video: Boolean, val title: String, val artist: String,
    val album: String = "", val asset: String? = null, val art: String? = null,
    val editTitle: String? = null, val editArtist: String? = null, val editArt: String? = null,
    val source: String? = null, val query: String? = null,
    val albumArtist: String? = null, val discNumber: Int? = null, val trackNumber: Int? = null
) {
    val name get() = editTitle ?: title
    val by get() = editArtist ?: artist
}
@Entity(indices = [Index("hash"), Index("uri")])
data class Asset(
    @PrimaryKey val id: String = uuid(), val root: String, val uri: String, val path: String,
    val hash: String, val size: Long, val duration: Long, val owned: Boolean = false,
    val youtube: String? = null, val format: String, val present: Boolean = true
)
@Entity data class Favorite(@PrimaryKey val track: String)
@Entity data class CustomAlbum(@PrimaryKey val id: String = uuid(), val title: String, val artist: String)
// Explicit album membership, including opted-in CSV rows.
@Entity(primaryKeys = ["album", "track"])
data class AlbumEntry(val album: String, val track: String, val position: Int)
data class AlbumPosition(val album: String, val position: Int)
@Entity data class Playlist(@PrimaryKey val id: String = uuid(), val title: String, val external: String? = null)
@Entity data class Entry(@PrimaryKey val id: String = uuid(), val playlist: String, val track: String, val position: Int)
@Entity data class Transfer(
    @PrimaryKey val id: String = uuid(), val root: String, val video: Boolean, val youtube: String?,
    val title: String, val artist: String, val state: String = "Queued", val reason: String = "",
    val progress: Int = 0, val target: String? = null, val batch: String? = null,
    val provisional: String? = null, val created: Long = System.currentTimeMillis()
)
@Entity data class Playback(@PrimaryKey val key: Int = 1, val queue: String, val current: Int,
    val position: Long, val repeat: Int, val shuffle: Boolean)
// An additive alias keeps old CSV source keys and corrected track pointers intact.
@Entity data class SpotifyLink(@PrimaryKey val identity: String, val track: String, val legacy: String)
@Entity data class ImportBatch(@PrimaryKey val id: String = uuid(), val count: Int)
@Entity data class ImportRow(@PrimaryKey val id: String, val batch: String, val track: String,
    val playlist: String?, val position: Int, val done: Boolean = false)

@Dao interface Catalog {
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertList(value: Playlist)
    @Query("SELECT COUNT(*) FROM Transfer WHERE target=:id AND state IN ('Running','Queued','Paused')") fun active(id: String): Int
    @Query("SELECT DISTINCT target FROM Transfer WHERE target IS NOT NULL AND state IN ('Running','Queued','Paused')")
    fun activeTargets(): List<String>
    @Query("SELECT * FROM Track ORDER BY rowid") fun tracks(): Flow<List<Track>>
    @Query("SELECT * FROM Asset") fun assets(): Flow<List<Asset>>
    @Query("SELECT * FROM Playlist ORDER BY title") fun lists(): Flow<List<Playlist>>
    @Query("SELECT * FROM CustomAlbum") fun customAlbums(): Flow<List<CustomAlbum>>
    @Query("SELECT * FROM CustomAlbum") fun storedAlbums(): List<CustomAlbum>
    @Query("SELECT * FROM AlbumEntry ORDER BY rowid") fun originalEntries(): List<AlbumEntry>
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertAlbums(albums: List<CustomAlbum>)
    @Query("SELECT album, MAX(position) AS position FROM AlbumEntry GROUP BY album") fun albumPositions(): List<AlbumPosition>
    @Query("SELECT * FROM AlbumEntry ORDER BY position, rowid") fun albumEntries(): Flow<List<AlbumEntry>>
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM AlbumEntry WHERE album=:id") fun nextAlbumPosition(id: String): Int
    @Query("DELETE FROM AlbumEntry WHERE album=:id AND track=:track") fun removeSong(id: String, track: String)
    @Query("DELETE FROM AlbumEntry WHERE album=:id") fun clearAlbum(id: String)
    @Query("DELETE FROM CustomAlbum WHERE id=:id") fun deleteAlbum(id: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun addSongs(entries: List<AlbumEntry>)
    @Upsert fun put(value: CustomAlbum)
    @Upsert fun put(value: AlbumEntry)
    @Query("SELECT e.* FROM Entry e LEFT JOIN ImportRow r ON r.id=e.id ORDER BY e.position, COALESCE(r.rowid, e.rowid), e.rowid") fun entries(): Flow<List<Entry>>
    @Query("SELECT track FROM Favorite") fun favorites(): Flow<List<String>>
    @Query("SELECT * FROM Transfer ORDER BY created DESC") fun jobs(): Flow<List<Transfer>>
    @Query("SELECT * FROM Track WHERE id=:id") fun track(id: String): Track?
    @Query("SELECT * FROM Asset WHERE id=:id") fun asset(id: String): Asset?
    @Query("SELECT * FROM Asset") fun allAssets(): List<Asset>
    @Query("SELECT * FROM Track") fun allTracks(): List<Track>
    @Query("SELECT DISTINCT asset FROM Track WHERE video=1 AND asset IS NOT NULL") fun videoAssets(): List<String>
    @Query("UPDATE Track SET video=:video WHERE asset=:asset AND video!=:video")
    fun correctMediaType(asset: String, video: Boolean)
    @Query("SELECT * FROM Transfer WHERE id=:id") fun job(id: String): Transfer?
    @Query("""SELECT * FROM Asset WHERE root=:root AND youtube=:videoId AND format IN ('m4a','webm')
        AND owned=1 AND present=1 AND duration>0 AND size>0 ORDER BY rowid DESC LIMIT 1""")
    fun cachedAudio(root: String, videoId: String): Asset?
    @Query("SELECT art FROM Track WHERE asset=:asset AND art IS NOT NULL LIMIT 1")
    fun savedArt(asset: String): String?
    @Query("""SELECT * FROM Transfer WHERE state='Queued' AND batch IS NULL
        AND (target IS NULL OR target NOT IN (SELECT target FROM Transfer WHERE state='Running' AND target IS NOT NULL))
        ORDER BY created, rowid LIMIT 1""")
    fun nextManual(): Transfer?
    @Query("""UPDATE Transfer SET state='Queued',reason='',progress=0 WHERE root=:root
        AND batch IS NOT NULL AND video=0 AND state='Paused' AND reason='Interrupted. Retry to restart.'
        AND target IN (SELECT id FROM Track WHERE asset IS NULL)
        AND target NOT IN (SELECT target FROM Transfer WHERE target IS NOT NULL AND state IN ('Running','Queued'))""")
    fun restoreInterrupted(root: String): Int
    @Query("SELECT EXISTS(SELECT 1 FROM Transfer WHERE root=:root AND state='Queued' AND batch IS NOT NULL AND video=0)")
    fun hasQueuedImport(root: String): Boolean
    @Query("SELECT * FROM Transfer WHERE state='Queued' ORDER BY created, rowid LIMIT 1") fun next(): Transfer?
    @Query("""SELECT * FROM Transfer WHERE state='Queued' AND batch=:batch AND video=0
        AND id NOT IN (:busy) AND target NOT IN (SELECT target FROM Transfer WHERE id IN (:busy) AND target IS NOT NULL)
        ORDER BY created, rowid LIMIT 1""")
    fun nextSong(batch: String, busy: List<String>): Transfer?
    @Query("UPDATE Transfer SET state='Paused',reason=:reason,progress=0 WHERE batch=:batch AND state IN ('Queued','Running')")
    fun pauseBatch(batch: String, reason: String = "Paused by you")
    @Query("""UPDATE Transfer SET state='Queued',reason='',progress=0
        WHERE batch=:batch AND root=:root AND state='Paused'
        AND target IN (SELECT id FROM Track WHERE asset IS NULL)
        AND target NOT IN (SELECT target FROM Transfer WHERE target IS NOT NULL AND state IN ('Running','Queued'))""")
    fun resumeBatch(batch: String, root: String): Int
    // Only explicit recovery may move pending work to the selected tree.
    // A prior attempt with a different tree must not disappear from the batch.
    @Query("""UPDATE Transfer SET root=:root,state='Queued',reason='',progress=0
        WHERE rowid IN (SELECT MAX(rowid) FROM Transfer
            WHERE batch=:batch AND state IN ('Paused','Failed','Queued') AND video=0
            AND (:onlyReason IS NULL OR (state='Paused' AND reason=:onlyReason))
            AND (state='Queued' OR target NOT IN (SELECT target FROM Transfer
                WHERE batch=:batch AND target IS NOT NULL AND state='Queued'))
            AND target IN (SELECT id FROM Track WHERE asset IS NULL)
            AND target NOT IN (SELECT target FROM Transfer WHERE target IS NOT NULL
                AND (state='Running' OR (state IN ('Queued','Paused') AND (batch IS NULL OR batch!=:batch))))
            GROUP BY target)""")
    fun recoverBatch(batch: String, root: String, onlyReason: String? = null): Int
    @Query("""UPDATE Transfer SET state='Queued',reason='',progress=0
        WHERE rowid IN (SELECT MIN(rowid) FROM Transfer
            WHERE batch=:batch AND root=:root AND state='Failed' AND video=0
            AND target IN (SELECT id FROM Track WHERE asset IS NULL)
            AND target NOT IN (SELECT target FROM Transfer WHERE target IS NOT NULL
                AND state IN ('Running','Queued','Paused'))
            GROUP BY target)""")
    fun retryFailed(batch: String, root: String): Int
    // Rebind only the rows the user explicitly retries. Older imports may
    // still refer to a previous tree URI after the folder was selected again.
    @Query("""UPDATE Transfer SET root=:root,state='Queued',reason='',progress=0
        WHERE rowid IN (SELECT MAX(rowid) FROM Transfer
            WHERE state='Failed' AND video=0 AND target IS NOT NULL
            AND target IN (SELECT id FROM Track WHERE asset IS NULL)
            AND target NOT IN (SELECT target FROM Transfer WHERE target IS NOT NULL
                AND state IN ('Running','Queued','Paused'))
            GROUP BY target)
        OR rowid IN (SELECT MAX(t.rowid) FROM Transfer t
            WHERE t.state='Failed' AND t.target IS NULL AND t.youtube IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM Asset a WHERE a.present=1 AND a.youtube=t.youtube
                AND ((t.video=1 AND a.format='mp4') OR (t.video=0 AND a.format IN ('m4a','webm'))))
            AND NOT EXISTS (SELECT 1 FROM Transfer b WHERE b.youtube=t.youtube AND b.video=t.video
                AND b.state IN ('Running','Queued','Paused'))
            GROUP BY t.youtube,t.video)""")
    fun retryAllFailed(root: String): Int
    @Query("""UPDATE Transfer SET root=:root,youtube=:youtube,state='Queued',progress=0,reason=''
        WHERE rowid=(SELECT MAX(rowid) FROM Transfer WHERE target=:target AND batch IS NOT NULL
            AND state='Failed' AND video=0) AND target IN (SELECT id FROM Track WHERE asset IS NULL)
            AND NOT EXISTS (SELECT 1 FROM Transfer WHERE target=:target AND state IN ('Queued','Running','Paused'))""")
    fun retryWithMatch(target: String, youtube: String, root: String): Int
    @Query("""UPDATE Transfer SET root=:root,state='Queued',progress=0,reason=''
        WHERE id=:id AND state IN ('Paused','Failed','Canceled')
        AND (target IS NULL OR (batch IS NULL OR target IN (SELECT id FROM Track WHERE asset IS NULL))
            AND NOT EXISTS (SELECT 1 FROM Transfer other WHERE other.target=Transfer.target
                AND other.state IN ('Running','Queued','Paused') AND other.id!=:id))""")
    fun retryOne(id: String, root: String): Int
    @Query("SELECT * FROM Transfer WHERE provisional IS NOT NULL") fun unfinished(): List<Transfer>
    @Query("UPDATE Transfer SET state='Paused',reason=:why,progress=0 WHERE state='Running' AND batch IS NOT NULL")
    fun pauseForVerification(why: String)
    @Query("UPDATE Transfer SET state='Paused',reason=:why WHERE state='Queued'") fun pauseAll(why: String)
    @Query("UPDATE Transfer SET state=:state,reason=:reason,progress=0 WHERE id=:id AND state!='Completed'") fun status(id: String, state: String, reason: String = "")
    @Query("UPDATE Transfer SET youtube=:youtube WHERE id=:id AND state='Running'") fun resolved(id: String, youtube: String)
    @Query("UPDATE Transfer SET provisional=:uri WHERE id=:id") fun journal(id: String, uri: String?)
    @Query("SELECT * FROM Playback WHERE `key`=1") fun playback(): Playback?
    @Query("DELETE FROM Favorite WHERE track=:id") fun unfavorite(id: String)
    @Query("DELETE FROM Entry WHERE playlist=:id") fun clear(id: String)
    @Query("DELETE FROM Playlist WHERE id=:id") fun deleteList(id: String)
    @Query("DELETE FROM Entry WHERE id=:id") fun remove(id: String)
    @Query("SELECT * FROM ImportRow WHERE track=:id AND done=0") fun pending(id: String): List<ImportRow>
    @Query("SELECT * FROM ImportRow WHERE id=:id") fun row(id: String): ImportRow?
    @Query("SELECT * FROM SpotifyLink") fun links(): List<SpotifyLink>
    @Query("SELECT * FROM ImportRow") fun imported(): List<ImportRow>
    @Upsert fun put(value: SpotifyLink)
    @Upsert fun put(value: Track)
    @Upsert fun put(value: Asset)
    @Upsert fun put(value: Favorite)
    @Upsert fun put(value: Playlist)
    @Upsert fun put(value: Entry)
    @Upsert fun put(value: Transfer)
    @Upsert fun put(value: Playback)
    @Upsert fun put(value: ImportRow)
    @Upsert fun put(value: ImportBatch)
}

@Database(entities = [Track::class, Asset::class, Favorite::class, Playlist::class, Entry::class,
    Transfer::class, Playback::class, ImportBatch::class, ImportRow::class, SpotifyLink::class,
    CustomAlbum::class, AlbumEntry::class],
    version = 3, autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)])
abstract class Store : RoomDatabase() {
    abstract fun catalog(): Catalog
    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, Store::class.java, "library.db")
                .addCallback(object : Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        // The singleton opens before the new process can claim any transfer.
                        db.execSQL("UPDATE Transfer SET state='Paused', reason='Interrupted. Retry to restart.' WHERE state='Running'")
                    }
                })
                .build().also { instance = it }
        }
    }
}
