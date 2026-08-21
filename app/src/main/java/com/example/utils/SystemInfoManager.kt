package com.example.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File

data class StorageInfo(
    val availableSpaceGB: Float,
    val totalSpaceGB: Float,
    val availableSpaceBytes: Long,
    val totalSpaceBytes: Long
)

data class MemoryInfo(
    val availableRamGB: Float,
    val totalRamGB: Float,
    val availableRamBytes: Long,
    val totalRamBytes: Long
)

object SystemInfoManager {
    fun getStorageInfo(context: Context): StorageInfo {
        val path = Environment.getDataDirectory()
        val stat = StatFs(path.path)
        val blockSize = stat.blockSizeLong
        val totalBlocks = stat.blockCountLong
        val availableBlocks = stat.availableBlocksLong

        val totalBytes = totalBlocks * blockSize
        val availableBytes = availableBlocks * blockSize

        return StorageInfo(
            availableSpaceGB = availableBytes / (1024f * 1024f * 1024f),
            totalSpaceGB = totalBytes / (1024f * 1024f * 1024f),
            availableSpaceBytes = availableBytes,
            totalSpaceBytes = totalBytes
        )
    }

    fun getMemoryInfo(context: Context): MemoryInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        return MemoryInfo(
            availableRamGB = memoryInfo.availMem / (1024f * 1024f * 1024f),
            totalRamGB = memoryInfo.totalMem / (1024f * 1024f * 1024f),
            availableRamBytes = memoryInfo.availMem,
            totalRamBytes = memoryInfo.totalMem
        )
    }
}
