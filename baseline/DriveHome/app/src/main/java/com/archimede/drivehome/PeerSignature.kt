package com.archimede.drivehome

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

@Suppress("DEPRECATION")
fun hasExactSigner(context:Context,pkg:String,expected:String):Boolean = runCatching {
 val pm=context.packageManager
 val signatures=if(Build.VERSION.SDK_INT>=28) pm.getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
 else pm.getPackageInfo(pkg,PackageManager.GET_SIGNATURES).signatures
 signatures?.size==1 && MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}==expected
}.getOrDefault(false)
