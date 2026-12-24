package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.tasks.TaskGroup
import com.example.data.tasks.TaskRepository
import com.example.data.workspace.CodeLanguage
import com.example.data.workspace.deleteTreeNoFollow
import com.example.ui.editor.CodeFormatter
import com.example.ui.editor.SoraEditorController
import com.example.ui.workspace.WorkspaceViewModel
import io.github.rosemoe.sora.widget.CodeEditor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSafetyTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun tempDir(name: String) =
    File(context.cacheDir, name).apply {
      deleteRecursively()
      mkdirs()
    }

  private fun waitFor(condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 8000
    while (!condition() && System.currentTimeMillis() < end) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    assertTrue("timed out", condition())
  }

  @Test
  fun `deleting a folder never follows symlinks out of it`() {
    val outside = tempDir("outside")
    val keep = File(outside, "keep.txt").apply { writeText("x") }
    val tree = tempDir("tree")
    Files.createSymbolicLink(File(tree, "link").toPath(), outside.toPath())

    assertTrue(tree.deleteTreeNoFollow())

    assertFalse(tree.exists())
    assertTrue(keep.exists())
  }

  @Test
  fun `a just added task can be deleted and unknown fields survive`() = runBlocking {
    val repo = TaskRepository(tempDir("tasks"))
    repo.loadTasks()
    val file = File(context.cacheDir, "tasks/.vscode/tasks.json")
    file.writeText("""{"inputs":[1],"tasks":[{"label":"a","command":"ls","args":["-l"]}]}""")

    val added = repo.addTask("b", "pwd", TaskGroup.RUN).last()
    assertEquals(listOf("a"), repo.deleteTask(added.id).map { it.label })

    assertTrue(file.readText().contains("inputs"))
    assertTrue(file.readText().contains("args"))
  }

  @Test
  fun `json formatting keeps slashes and refuses trailing text`() {
    val url = """{"u":"http://a/b"}"""
    assertTrue(CodeFormatter.format(url, CodeLanguage.JSON, 2).getOrThrow().contains("http://a/b"))
    assertTrue(CodeFormatter.format("$url extra", CodeLanguage.JSON, 2).isFailure)
  }

  @Test
  fun `find and replace survive an empty or half typed pattern`() {
    val controller = SoraEditorController()
    val editor = CodeEditor(context)
    editor.setText("abc")
    controller.editor = editor

    controller.findNext()
    controller.findPrevious()
    controller.replaceCurrent("x")
    controller.replaceAll("x")
    controller.search("(", matchCase = false, useRegex = true)
    controller.findNext()

    assertEquals("abc", editor.text.toString())
  }

  @Test
  fun `closing a dirty tab asks first and clean tabs follow the disk`() {
    val vm = WorkspaceViewModel(context as Application)
    val name = "safety_${System.nanoTime()}.txt"
    vm.createFile("", name)
    waitFor { vm.uiState.value.activeTabPath == name }

    File(vm.repository.workspaceRoot, name).writeText("from terminal")
    vm.refreshTree()
    waitFor { vm.uiState.value.activeTab?.currentContent == "from terminal" }

    vm.onEditorTextChanged(name, "unsaved")
    vm.requestCloseTab(name)
    assertEquals(name, vm.uiState.value.pendingClosePath)
    assertEquals("unsaved", vm.uiState.value.activeTab?.currentContent)

    vm.saveAndCloseTab()
    waitFor { vm.uiState.value.tabs.none { it.relativePath == name } }
    assertNull(vm.uiState.value.pendingClosePath)
    assertEquals("unsaved", File(vm.repository.workspaceRoot, name).readText())
  }
}
