package com.example.data.workspace

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Recursive delete that removes symlinks themselves and never follows them. Kotlin's
 * [File.deleteRecursively] follows directory symlinks, so a link to /sdcard inside the workspace or
 * the Ubuntu rootfs would delete the user's phone storage.
 */
fun File.deleteTreeNoFollow(): Boolean {
  val root = toPath()
  if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return true
  return runCatching {
      Files.walkFileTree(
        root,
        object : SimpleFileVisitor<Path>() {
          override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            Files.delete(file)
            return FileVisitResult.CONTINUE
          }

          override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            Files.delete(dir)
            return FileVisitResult.CONTINUE
          }
        },
      )
    }
    .isSuccess
}
