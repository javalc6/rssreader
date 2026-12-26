package livio.rssreader.backend

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.PopupMenu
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
import androidx.core.content.edit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import livio.rssreader.BuildConfig
import livio.rssreader.R
import livio.rssreader.RSSReader
import livio.rssreader.backend.UserDB
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import tools.FileHandler
import tools.FileManager
import java.io.File
import java.util.Calendar
import java.util.Random
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/*
BackupManager: handles backup, restore and auto-recovery file.

Extracted from RSSReader. The class implements FileHandler, so it is the object
that FileManager calls back to encode (backup) and decode (restore) the data file.

Usage from the activity:
  private val backupManager by lazy { BackupManager(this, prefs) { restart() } }
  onCreate()           -> backupManager.checkAutoRecovery()
  onDestroy()          -> backupManager.createAutoRecoveryIfNeeded()
  onResume()           -> backupManager.suggestBackupIfNeeded()
  menu backup          -> backupManager.doBackup()
  menu restore         -> backupManager.startRestore(anchorView)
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

    /**///////////////////////////////////////// */
    // auto-recovery
    /**///////////////////////////////////////// */

    /** Evaluates whether the auto-recovery file is missing or too old. Call from onCreate(). */
    fun checkAutoRecovery() {
        createRecoveryFile = false
        val owndir = activity.getExternalFilesDir(null)
        if (owndir != null) {
            val backupFile = File(owndir, BACKUP_FILENAME)
            if (backupFile.exists()) {
                val age = System.currentTimeMillis() - backupFile.lastModified()
                if (age > AUTO_BACKUP_MAX_AGE)  // file is too old
                    createRecoveryFile = true
            } else createRecoveryFile = true
        }
    }

    /** Writes the auto-recovery file if checkAutoRecovery() asked for it. Call from onDestroy(). */
    fun createAutoRecoveryIfNeeded() {
        if (createRecoveryFile)
            fileManager.createAutoRecovery(BACKUP_FILENAME)
    }

    /**///////////////////////////////////////// */
    // manual backup / restore
    /**///////////////////////////////////////// */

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
    fun startRestore(onShowRestoreDialog: () -> Unit) {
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
        editor.putLong(PREF_BACKUP_TIME, timestamp)
        editor.putString(PREF_BACKUP_ORIGIN, "encodeBackup")
        editor.apply()
        // common part
        val obj = JSONObject()
        obj.put("version", 1) // version 1 of backup file format
        obj.put("name", BuildConfig.APPLICATION_ID) // package name
        obj.put("timestamp", timestamp) // backup timestamp in milliseconds
        // userfeeds part
        val ft = UserDB.getInstance(activity, prefs)
        obj.put("userfeeds", JSONArray(ft.userFeeds))
        // usercats part
        obj.put("usercats", JSONArray(ft.userCats))
        // deletednativefeeds part
        obj.put("deletednativefeeds", JSONArray(ft.deletedNativeFeeds))
        // prefs part
        val pref = prefs.all
        val jprefs = JSONObject()
        if (pref != null) {
            for ((key, value) in pref) if ((key != "config_date") && (key != RSSReader.PREF_CLIENT_VERSION) &&
                (value is String || value is Boolean
                        || value is Int || value is Long)
            ) jprefs.put(key, value)
            obj.put("prefs", jprefs)
        }
        return obj.toString()
    }


    @Throws(JSONException::class)
    override fun decodeFile(content: String): Boolean {
        val obj = JSONObject(content)
        val version = obj.optLong("version")
        val name = obj.optString("name")
        val timestamp = obj.optLong("timestamp")
        //		Log.w(tag, "decodeBackup:  " + version);
        if (name != BuildConfig.APPLICATION_ID) return false
        // userfeeds part
        val juserfeeds = obj.optJSONArray("userfeeds")
        //        Log.w(tag, "decodeBackup:juserfeeds  " + juserfeeds);
        val listUserFeeds = ArrayList<Array<String?>?>()
        if (juserfeeds != null) {
            for (i in 0..<juserfeeds.length()) {
                val feed = juserfeeds.getJSONArray(i)
                if (feed.length() == UserDB.FEED_SIZE) {
                    val aFeed = arrayOfNulls<String>(UserDB.FEED_SIZE)
                    for (j in 0..<UserDB.FEED_SIZE) {
                        aFeed[j] = feed.getString(j)
                    }
                    listUserFeeds.add(aFeed)
                } else Log.e(TAG, "decodeBackup: incorrect number of elements in $feed")
            }
        }
        // usercats part
        val jusercats = obj.optJSONArray("usercats")
        //        Log.w(tag, "decodeBackup:jusercats  " + jusercats);
        val listUserCats = ArrayList<Array<String?>?>()
        if (jusercats != null) {
            for (i in 0..<jusercats.length()) {
                val cat = jusercats.getJSONArray(i)
                if (cat.length() == UserDB.CAT_SIZE) {
                    val aCat = arrayOfNulls<String>(UserDB.CAT_SIZE)
                    for (j in 0..<UserDB.CAT_SIZE) {
                        aCat[j] = cat.getString(j)
                    }
                    listUserCats.add(aCat)
                } else Log.e(TAG, "decodeBackup: incorrect number of elements in $cat")
            }
        }
        // deletednativefeeds part
        val jdeletednativefeeds = obj.optJSONArray("deletednativefeeds")
        Log.w(TAG, "decodeBackup:jdeletednativefeeds  $jdeletednativefeeds")
        val deletedNativeFeeds = HashSet<String?>()
        if (jdeletednativefeeds != null) {
            for (i in 0..<jdeletednativefeeds.length()) deletedNativeFeeds.add(
                jdeletednativefeeds.getString(
                    i
                )
            )
        }
        //sync to file if needed
        if (listUserFeeds.size + listUserCats.size + deletedNativeFeeds.size > 0) {
            val ft = UserDB.getInstance(
                activity,
                prefs,
                listUserFeeds,
                listUserCats,
                deletedNativeFeeds
            ) //create feedstree with restored user feeds
            ft.synctoFile(activity) //write restored user feeds to file
        }

        // prefs part
        val jprefs = obj.optJSONObject("prefs")
        //		Log.w(tag, "decodeBackup:jprefs  " + jprefs);
        if (jprefs != null) {
            prefs.edit {
                val pref = jprefs.keys()
                while (pref.hasNext()) {
                    val mPref = pref.next()
                    val tPref = jprefs.get(mPref)
                    // String, Boolean, Long
                    if (tPref is Boolean) {
                        putBoolean(mPref, tPref)
                    } else if (tPref is String) {
                        putString(mPref, tPref)
                    } else if (tPref is Int) {
                        putInt(mPref, tPref)
                    } else if (tPref is Long) {
                        putLong(mPref, tPref)
                    } else Log.w(TAG, "decodeBackup, unexpected pref: $mPref")
                }
            }
            onRestoreCompleted() // the activity recreates itself to apply restored preferences
        }
        return true
    }

    companion object {
        private const val TAG = "BackupManager"

        val APP_FOLDER: String? =
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) "livio" + File.separator + "rssreader" else Environment.DIRECTORY_DOWNLOADS

        private const val EXTENDED_BACKUP_FILENAME = "rssreader.backup"
        private const val BACKUP_FILENAME = "backup.z"

        private const val PREF_BACKUP_TIME = "backup_time" // backup date
        private const val PREF_BACKUP_ORIGIN = "backup_origin" // backup origin

        private const val AUTO_BACKUP_MAX_AGE = 7L * 24L * 3600L * 1000L // 7 days
    }
}

@Composable
fun RestoreDialog(
    onLocalStorageClick: () -> Unit,
    onExternalStorageClick: () -> Unit,
    onDismissRequest: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(R.string.restore))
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
                        text = stringResource(R.string.local_storage),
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
                        text = stringResource(R.string.ext_storage),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(android.R.string.cancel))
            }
        }
    )
}