package com.lostf1sh.pixelplayeross.data.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LinkDownloadMigrationTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        databaseClass = PixelPlayerDatabase::class.java,
    )

    @Test
    fun migrationFromSixToSevenKeepsLocalSongsAndDropsServerLibraries() {
        migrationHelper.createDatabase(DATABASE_NAME, 6).apply {
            execSQL("INSERT INTO albums (id, title, artist_name, artist_id, album_art_uri_string, song_count, date_added, year) VALUES (1, 'Album', 'Artist', 1, NULL, 2, 0, 2000)")
            execSQL("INSERT INTO artists (id, name, track_count) VALUES (1, 'Artist', 2)")
            for ((id, sourceType) in listOf(7 to 0, -7 to 5)) {
                execSQL(
                    "INSERT INTO songs (id, title, artist_name, artist_id, album_artist_id, album_name, album_id, " +
                        "content_uri_string, duration, file_path, parent_directory_path, source_type) " +
                        "VALUES ($id, 'Song', 'Artist', 1, 1, 'Album', 1, 'uri$id', 1000, '', '', $sourceType)"
                )
                execSQL("INSERT INTO playlist_songs (playlist_id, song_id, sort_order) VALUES ('p', '$id', ${id + 10})")
            }
            close()
        }

        migrationHelper.runMigrationsAndValidate(
            name = DATABASE_NAME,
            version = 7,
            validateDroppedTables = true,
            MIGRATION_6_7,
        ).use { database ->
            fun values(query: String) = database.query(query).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertThat(values("SELECT id FROM songs")).containsExactly("7")
            assertThat(values("SELECT song_id FROM playlist_songs")).containsExactly("7")
            assertThat(values("SELECT source_key FROM link_downloads")).isEmpty()
        }
    }

    @Test
    fun migrationFromSevenToEightAddsAnEmptySongOrder() {
        migrationHelper.createDatabase(DATABASE_NAME, 7).close()

        migrationHelper.runMigrationsAndValidate(
            name = DATABASE_NAME,
            version = 8,
            validateDroppedTables = true,
            MIGRATION_7_8,
        ).use { database ->
            database.query("SELECT * FROM song_order").use { assertThat(it.count).isEqualTo(0) }
        }
    }

    @Test
    fun migrationFromEightToNineForgetsLyricsTakenFromFiles_keepsSavedOnes() {
        migrationHelper.createDatabase(DATABASE_NAME, 8).apply {
            execSQL("INSERT INTO albums (id, title, artist_name, artist_id, album_art_uri_string, song_count, date_added, year) VALUES (1, 'Album', 'Artist', 1, NULL, 1, 0, 2000)")
            execSQL("INSERT INTO artists (id, name, track_count) VALUES (1, 'Artist', 1)")
            execSQL(
                "INSERT INTO songs (id, title, artist_name, artist_id, album_artist_id, album_name, album_id, " +
                    "content_uri_string, duration, file_path, parent_directory_path, source_type, lyrics) " +
                    "VALUES (7, 'Song', 'Artist', 1, 1, 'Album', 1, 'uri', 1000, '', '', 0, 'from the file')"
            )
            execSQL("INSERT INTO lyrics (songId, content, isSynced, source) VALUES (7, 'saved', 0, 'manual')")
            close()
        }

        migrationHelper.runMigrationsAndValidate(
            name = DATABASE_NAME,
            version = 9,
            validateDroppedTables = true,
            MIGRATION_8_9,
        ).use { database ->
            database.query("SELECT songs.lyrics, lyrics.content FROM songs JOIN lyrics ON songId = id").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.isNull(0)).isTrue()
                assertThat(cursor.getString(1)).isEqualTo("saved")
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "link-download-migration-test"
    }
}
