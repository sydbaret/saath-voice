package `in`.saath.voice.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import `in`.saath.voice.domain.Contact

@Entity(tableName = "contacts")
data class ContactRow(
    @PrimaryKey val id: String,
    val exactName: String,
    val spokenName: String,
    val hindiPronunciation: String,
    val bengaliPronunciation: String,
    val nicknames: String,
    val relationships: String,
    val languageVariations: String
) {
    fun toContact() = Contact(exactName, spokenName, hindiPronunciation, bengaliPronunciation,
        id, relationships, NicknameStorage.decode(nicknames), languageVariations)
}

internal fun Contact.toRow(): ContactRow {
    require(exactName.isNotBlank() && id.isNotBlank()) { "A contact name and ID are required" }
    return ContactRow(id, exactName.trim(), spokenName, hindiPronunciation, bengaliPronunciation,
        NicknameStorage.encode(nicknamesList), relationships, languageVariations)
}

// A durable marker prevents a crash after import from resurrecting contacts on next launch.
@Entity(tableName = "completed_imports")
data class CompletedImport(@PrimaryKey val source: String)

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY rowid")
    suspend fun all(): List<ContactRow>

    @Query("SELECT id FROM contacts")
    suspend fun existingIds(): List<String>

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun find(id: String): ContactRow?

    @Upsert
    suspend fun save(row: ContactRow)

    @Insert
    suspend fun importRows(rows: List<ContactRow>)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM contacts")
    suspend fun clear()

    @Query("SELECT EXISTS(SELECT 1 FROM completed_imports WHERE source = 'contact_prefs')")
    suspend fun imported(): Boolean

    @Insert
    suspend fun markImported(marker: CompletedImport)

    @Query("SELECT source FROM completed_imports WHERE source LIKE 'repair:%'")
    suspend fun pendingRepairs(): List<String>

    @Query("DELETE FROM completed_imports WHERE source = :key")
    suspend fun finishRepair(key: String): Int
}

@Database(entities = [ContactRow::class, CompletedImport::class], version = 1)
abstract class ContactDatabase : RoomDatabase() {
    abstract fun contacts(): ContactDao
}
