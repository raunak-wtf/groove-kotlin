package com.groove.music.data

import android.content.Context
import androidx.room.*
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity
internal data class ChatSnapshot(
    @PrimaryKey val id: String,
    val sealedBody: ByteArray,
    val touched: Long,
    val draft: Boolean,
)

@Dao
internal interface ChatDao {
    @Query("SELECT sealedBody FROM ChatSnapshot WHERE id = :id")
    fun read(id: String): ByteArray?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun write(row: ChatSnapshot)

    @Query("DELETE FROM ChatSnapshot WHERE id = :id")
    fun remove(id: String)

    @Query("DELETE FROM ChatSnapshot WHERE id IN (SELECT id FROM ChatSnapshot WHERE draft = 0 ORDER BY touched DESC, rowid DESC LIMIT -1 OFFSET 64)")
    fun trim()
}

@Database(entities = [ChatSnapshot::class], version = 1, exportSchema = false)
internal abstract class ChatDatabase : RoomDatabase() {
    abstract fun snapshots(): ChatDao
}

internal object SnapshotCipher {
    fun seal(key: SecretKey, path: String, session: String, body: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == 12)
        cipher.updateAAD("$path\n$session".toByteArray())
        return cipher.iv + cipher.doFinal(body.toByteArray())
    }

    fun open(key: SecretKey, path: String, session: String, bytes: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("$path\n$session".toByteArray())
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
}

// Called on IO. Open Room only when chat is actually used.
internal class ChatCache(context: Context, private val key: () -> SecretKey) {
    private val legacy = LibraryCache(context, key, "chat-snapshots")
    private val db by lazy { Room.databaseBuilder(context.applicationContext, ChatDatabase::class.java, "chat.db").build() }
    private fun id(path: String) = MessageDigest.getInstance("SHA-256").digest(path.toByteArray())
        .joinToString("") { "%02x".format(it) }

    @Synchronized fun save(path: String, session: String, content: String) {
        if (content.length > 500_000) return remove(path)
        runCatching {
            val row = ChatSnapshot(id(path), SnapshotCipher.seal(key(), path, session, content),
                System.currentTimeMillis(), path.startsWith("draft/"))
            db.runInTransaction {
                db.snapshots().write(row)
                db.snapshots().trim()
            }
            legacy.remove(path)
        }
    }

    @Synchronized fun read(path: String, session: String): String? = runCatching {
        val bytes = db.snapshots().read(id(path))
        if (bytes == null) legacy.read(path, session)?.also { save(path, session, it) }
        else SnapshotCipher.open(key(), path, session, bytes)
    }.getOrNull()

    @Synchronized fun remove(path: String) {
        legacy.remove(path)
        runCatching { db.snapshots().remove(id(path)) }
    }
}
