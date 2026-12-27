package com.archimede.drivenav

import android.content.Context
import java.io.File

/** User-initiated download of the previously audited immutable snapshot. */
internal object LocalCameraDownload {
 fun directory(context:Context)=File(context.noBackupFilesDir,"road-camera-local")
 suspend fun install(context:Context,progress:(Float)->Unit):LocalCameraArchive.Summary=
  VerifiedPackDownload.consume(directory(context),OfflineDownloadSpec(LocalCameraArchive.URL,LocalCameraArchive.BYTES,LocalCameraArchive.SHA),128L*1024*1024,progress){stage->
   stage.inputStream().use{LocalCameraArchive.importVerified(directory(context),it)}
  }
}
