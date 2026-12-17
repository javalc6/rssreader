package livio.rssreader.backend

import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.util.Log
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import livio.rssreader.BuildConfig
import livio.rssreader.R
import livio.rssreader.RSSReader
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import tools.FileHandler
import tools.FileManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Date
import java.util.Random

/*
BackupManager: handles backup, restore, auto-recovery file and the "backup hint" dialog.

Extracted from RSSReader. The class implements FileHandler, so it is the object
that FileManager calls back to encode (backup) and decode (restore) the data file.

Usage from the activity:
  private val backupManager by lazy { BackupManager(this, prefs) { restart() } }
  onCreate()           -> backupManager.checkAutoRecovery()
  onDestroy()          -> backupManager.createAutoRecoveryIfNeeded()
  onResume()           -> backupManager.suggestBackupIfNeeded()
  menu backup          -> backupManager.doBackup()
  menu restore         -> backupManager.startRestore(...)
  onActivityResult()   -> backupManager.processActivityResult(...)
  onRequestPermissionsResult() -> backupManager.processRequestPermissionsResult(...)
*/
class BackupManager(
    private val activity: RSSReader,
    private val prefs: SharedPreferences,
    private val onRestoreCompleted: () -> Unit
) : FileHandler {

    // created lazily: FileManager must not be built before the activity is attached to a context
    private val fileManager: FileManager by lazy {
        FileManager(activity, this, true, APP_FOLDER)
    }

    private var createRecoveryFile = false
    private val randomBackupHint = Random()

    /**
     * Executes the backup by delegation to FileManager.
     */
    fun doBackup() {
        if ((Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) || !fileManager.createFileSAF(
                EXTENDED_BACKUP_FILENAME
            )
        ) { //scopedstorage
            val authorityFp = BuildConfig.APPLICATION_ID + ".FileProvider"
            fileManager.saveFile(
                EXTENDED_BACKUP_FILENAME,
                BACKUP_FILENAME,
                authorityFp,
                R.mipmap.ic_launcher
            )
        }
    }

    /**
     * Starts the restore procedure.
     * @param anchor view used to anchor the popup menu on Android 10 or earlier
     * @param onShowRestoreDialog callback invoked when the restore dialog needs to be shown
     */
    fun startRestore(anchor: View, onShowRestoreDialog: () -> Unit) {
        //scopedstorage (Unfortunately in Android 11 it is not possible to safely use filename2uri_downloads_Q(), so we use SAF for the restore anyway, as in the case of external storage
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
            fileManager.openFileSAF(
                FileManager.EXTENDED_BACKUP_MIMETYPE_ONEDRIVE,
                false
            ) //scopedstorage, use SAF on Android 11 or later
        } else {
            onShowRestoreDialog()
        }
    }

    fun restoreLocalFile() {
        fileManager.readLocalFile(
            EXTENDED_BACKUP_FILENAME,
            BACKUP_FILENAME
        )
    }

    fun restoreExternalFile() {
        fileManager.readExternalFile()
    }

    /** Forwards the result of an activity to the FileManager; returns true if it was consumed. */
    fun processActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean =
        fileManager.processActivityResult(requestCode, resultCode, data)

    fun processRequestPermissionsResult(requestCode: Int) =
        fileManager.processRequestPermissionsResult(requestCode)

    /**///////////////////////////////////////// */
    // backup hint
    /**///////////////////////////////////////// */

    /** Randomly suggests the user to do a backup, if never done before. Call from onResume(). */
    fun suggestBackupIfNeeded(onSuggestBackup: () -> Unit) {
        if (randomBackupHint.nextInt(20) != 0) return
        if (prefs.getLong(PREF_BACKUP_TIME, -1) != -1L) return //backup already performed

        // Check if user feeds exist via prefs or UserDB
        if (prefs.getString(PREF_BACKUP_FEEDS, null) == null && prefs.all.isEmpty()) return

        if (prefs.getLong(PREF_BACKUP_DIALOG, -1) != -1L) return //hint already shown once
        prefs.edit {
            putLong(PREF_BACKUP_DIALOG, System.currentTimeMillis())
        }
        onSuggestBackup()
    }

    /**///////////////////////////////////////// */
    // FileHandler implementation
    /**///////////////////////////////////////// */

    override fun getMimeType(): String {
        return activity.getString(R.string.backup_mimetype)
    }

    @Throws(JSONException::class)
    override fun encodeFile(): String {
// write origin of backup in preferences		
        val editor = prefs.edit()
        val c = Calendar.getInstance()
        val timestamp = c.timeInMillis
        val formattedDate = Date(timestamp).toString()
        val backupDevice = Build.MANUFACTURER + " " + Build.MODEL
        editor.putString(PREF_BACKUP_DATE, formattedDate)
        editor.putLong(PREF_BACKUP_TIME, timestamp)
        editor.putString(PREF_BACKUP_DEVICE, backupDevice)

        val fileJson = JSONObject()
        fileJson.put("app_name", activity.getString(R.string.app_name))
        fileJson.put("app_version", BuildConfig.VERSION_NAME)
        fileJson.put("timestamp", timestamp)
        fileJson.put("date", formattedDate)
        fileJson.put("device", backupDevice)

        val feedsStr = prefs.getString(PREF_BACKUP_FEEDS, "[]")
        val catsStr = prefs.getString(PREF_BACKUP_CATEGORIES, "[]")
        val feedsArray = JSONArray(feedsStr ?: "[]")
        val catsArray = JSONArray(catsStr ?: "[]")

        fileJson.put("feeds", feedsArray)
        fileJson.put("categories", catsArray)
        editor.apply()

        createRecoveryFile = false //backup correctly written, do not create recovery file
        return fileJson.toString()
    }

    @Throws(JSONException::class)
    override fun decodeFile(content: String): Boolean {
        createRecoveryFile = true //start recovery mode

        val fileJson = JSONObject(content)
        val editor = prefs.edit()
        editor.putString(PREF_BACKUP_DATE, fileJson.optString("date", ""))
        editor.putLong(PREF_BACKUP_TIME, fileJson.optLong("timestamp", -1))
        editor.putString(PREF_BACKUP_DEVICE, fileJson.optString("device", ""))

        val feeds: JSONArray? = fileJson.optJSONArray("feeds")
        if (feeds != null) {
            editor.putString(PREF_BACKUP_FEEDS, feeds.toString())
        }
        val categories: JSONArray? = fileJson.optJSONArray("categories")
        if (categories != null) {
            editor.putString(PREF_BACKUP_CATEGORIES, categories.toString())
        }
        editor.apply()

        createAutoRecoveryFile()
        createRecoveryFile = false

        onRestoreCompleted()
        return true
    }

    /**///////////////////////////////////////// */
    // Auto Recovery management
    /**///////////////////////////////////////// */

    fun checkAutoRecovery() {
        val recoveryFile = getRecoveryFile()
        if (recoveryFile != null && recoveryFile.exists()) {
            try {
                val fis = FileInputStream(recoveryFile)
                val data = ByteArray(recoveryFile.length().toInt())
                fis.read(data)
                fis.close()
                val content = String(data, StandardCharsets.UTF_8)
                val fileJson = JSONObject(content)
                val editor = prefs.edit()
                val feeds: JSONArray? = fileJson.optJSONArray("feeds")
                if (feeds != null) {
                    editor.putString(PREF_BACKUP_FEEDS, feeds.toString())
                }
                val categories: JSONArray? = fileJson.optJSONArray("categories")
                if (categories != null) {
                    editor.putString(PREF_BACKUP_CATEGORIES, categories.toString())
                }
                editor.apply()

                if (recoveryFile.delete()) {
                    Log.d(TAG, "Auto-recovery file processed and deleted.")
                }
			} catch (_: OutOfMemoryError) {//out of memory guard
				System.gc()
                Log.e(TAG, "OutOfMemoryError processing auto-recovery file")
			} catch (e: Exception) {
                Log.e(TAG, "Error processing auto-recovery file: $e")
            }
        }
    }

    fun createAutoRecoveryIfNeeded() {
        if (createRecoveryFile) {
            createAutoRecoveryFile()
        }
    }

    private fun createAutoRecoveryFile() {
        val recoveryFile = getRecoveryFile() ?: return
        val fileJson = JSONObject()
        try {
            val feedsStr = prefs.getString(PREF_BACKUP_FEEDS, "[]")
            val catsStr = prefs.getString(PREF_BACKUP_CATEGORIES, "[]")
            fileJson.put("feeds", JSONArray(feedsStr ?: "[]"))
            fileJson.put("categories", JSONArray(catsStr ?: "[]"))

            val fileJsonString = fileJson.toString()
            val fos = FileOutputStream(recoveryFile)
            fos.write(fileJsonString.toByteArray(StandardCharsets.UTF_8))
            fos.close()
            Log.d(TAG, "Auto-recovery file created successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "Error writing auto-recovery file: $e")
        }
    }

    private fun getRecoveryFile(): File? {
        val storageDir: File? = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (storageDir == null) {
            Log.e(TAG, "External storage Directory Downloads not available")
            return null
        }
        return File(storageDir, RECOVERY_FILENAME)
    }

    companion object {
        private const val TAG = "BackupManager"

        const val BACKUP_FILENAME = "pRSSReader.rss"
        const val EXTENDED_BACKUP_FILENAME = "pRSSReader.rss.txt"
        const val RECOVERY_FILENAME = "pRSSReader.recovery.txt"
        const val APP_FOLDER = "pRSSReader"

        const val PREF_BACKUP_DATE = "backup_date"
        const val PREF_BACKUP_TIME = "backup_time"
        const val PREF_BACKUP_DEVICE = "backup_device"
        const val PREF_BACKUP_FEEDS = "backup_feeds"
        const val PREF_BACKUP_CATEGORIES = "backup_categories"

        private const val PREF_BACKUP_DIALOG = "backup_dialog"
    }
}

@Composable
fun RestoreDialog(
    onLocalStorageClick: () -> Unit,
    onExternalStorageClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = context.getString(R.string.restore))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onLocalStorageClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = context.getString(R.string.local_storage),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = onExternalStorageClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = context.getString(R.string.ext_storage),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = context.getString(android.R.string.cancel))
            }
        }
    )
}

@Composable
fun BackupHintDialog(
    onBackupClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        text = {
            Text(
                text = context.getString(R.string.backup_hint),
                style = MaterialTheme.typography.bodyLarge
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onBackupClick()
                onDismissRequest()
            }) {
                Text(context.getString(R.string.backup))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(context.getString(android.R.string.cancel))
            }
        }
    )
}
