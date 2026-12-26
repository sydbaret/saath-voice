package `in`.saath.voice.data.local

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import `in`.saath.voice.domain.Contact

@Entity(tableName = "contacts", indices = [Index(value = ["whatsAppNumber"], unique = true)])
data class ContactRow(
    @PrimaryKey val id: String,
    val exactName: String,
    val spokenName: String,
    val hindiPronunciation: String,
    val bengaliPronunciation: String,
    val nicknames: String,
    val relationships: String,
    val languageVariations: String,
    @ColumnInfo(defaultValue = "0") val variationsApproved: Boolean = false,
    val whatsAppNumber: String? = null,
    val portrait: String? = null
) {
    fun toContact(names: List<String> = NicknameStorage.decode(nicknames)) =
        Contact(exactName, spokenName, hindiPronunciation, bengaliPronunciation,
            id, relationships, names, languageVariations, variationsApproved,
            whatsAppNumber?.takeIf(Contact::isValidWhatsAppNumber), portrait)
}

internal fun Contact.toRow(): ContactRow {
    require(Contact.hasDisplayName(exactName) && id.isNotBlank()) { "A contact name and ID are required" }
    require(whatsAppNumber == null || Contact.isValidWhatsAppNumber(whatsAppNumber))
    return ContactRow(id, exactName.trim(), spokenName, hindiPronunciation, bengaliPronunciation,
        NicknameStorage.encode(nicknamesList), relationships, languageVariations, variationsApproved, whatsAppNumber, portrait)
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

    @Query("SELECT EXISTS(SELECT 1 FROM contacts WHERE whatsAppNumber = :number AND id != :id)")
    suspend fun numberInUse(number: String, id: String): Boolean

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

@Database(
    entities = [ContactRow::class, CompletedImport::class],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)]
)
abstract class ContactDatabase : RoomDatabase() {
    abstract fun contacts(): ContactDao
}
