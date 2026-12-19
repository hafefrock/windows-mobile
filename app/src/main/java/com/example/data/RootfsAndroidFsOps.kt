package com.example.data

import java.io.File

/** Implementasi [RootfsFsOps] untuk Android memakai `android.system.Os` (API 21+, minSdk proyek = 24). */
internal object AndroidRootfsFsOps : RootfsFsOps {
    override fun symlink(target: String, link: File) {
        android.system.Os.symlink(target, link.path)
    }

    override fun chmod(file: File, mode: Int) {
        android.system.Os.chmod(file.path, mode)
    }
}
