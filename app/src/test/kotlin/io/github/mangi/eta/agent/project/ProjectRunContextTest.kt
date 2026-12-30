package io.github.mangi.eta.agent.project

import io.github.mangi.eta.agent.terminal.LinuxExecutionBackend
import io.github.mangi.eta.agent.terminal.SharedFolderMount
import io.github.mangi.eta.agent.terminal.TerminalEnvironment
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.repository.ProjectRepository
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectRunContextTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun project(
        id: String = "p-1",
        name: String = "Demo",
        instructions: String = "",
        kind: ProjectWorkingDirKind = ProjectWorkingDirKind.NONE,
        path: String? = null,
    ) = Project(
        id = id,
        name = name,
        instructions = instructions,
        workingDirKind = kind,
        workingDirPath = path,
        createdAt = 1L,
        updatedAt = 2L,
    )

    private fun snapshot(
        userWorkspacePath: String,
        backend: LinuxExecutionBackend = LinuxExecutionBackend.PROOT,
        rootfsPath: String? = "/rootfs",
        sharedMounts: List<SharedFolderMount> = emptyList(),
    ) = ProjectWorkingDirSnapshot(
        userWorkspacePath = userWorkspacePath,
        linuxBackend = backend,
        linuxRootfsPath = rootfsPath,
        sharedMounts = sharedMounts,
    )

    @Test
    fun normalizeWorkspaceRelativePathAcceptsCleanPathsAndRejectsTraversal() {
        assertEquals("eta-demo", ProjectRepository.normalizeWorkspaceRelativePath("eta-demo"))
        assertEquals("apps/eta", ProjectRepository.normalizeWorkspaceRelativePath("/workspace/apps/eta/"))
        assertEquals(".", ProjectRepository.normalizeWorkspaceRelativePath("/workspace"))
        assertEquals(".", ProjectRepository.normalizeWorkspaceRelativePath("."))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("../etc"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("apps/../../etc"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("/storage/emulated/0"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("bad\u0000name"))
    }

    @Test
    fun workingDirResolverMapsWorkspaceByBackend() {
        val workspaceRoot = tempFolder.newFolder("workspace")
        val subProjectDir = File(workspaceRoot, "my-app").apply { mkdirs() }

        // proot：/workspace 宿主是私有工作区，Android 锚点同目录。
        val proot = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.WORKSPACE, path = "my-app"),
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.PROOT),
        )
        assertNotNull(proot)
        assertEquals("/workspace/my-app", proot!!.linuxCwd)
        assertEquals("${workspaceRoot.absolutePath}/my-app", proot.androidCwd)
        assertEquals(subProjectDir.canonicalFile, proot.readableHostDir)

        // chroot：/workspace 宿主是 /data/local/tmp/eta；App 读不到时 guide 回退私有同名目录。
        val chroot = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.WORKSPACE, path = "my-app"),
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.CHROOT),
        )
        assertNotNull(chroot)
        assertEquals("/workspace/my-app", chroot!!.linuxCwd)
        assertEquals("/data/local/tmp/eta/my-app", chroot.androidCwd)
        assertEquals(subProjectDir.canonicalFile, chroot.readableHostDir)

        // 工作区根与非法路径。
        val root = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.WORKSPACE, path = "."),
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.PROOT),
        )
        assertEquals("/workspace", root!!.linuxCwd)
        assertEquals(workspaceRoot.absolutePath, root.androidCwd)
        assertNull(
            ProjectWorkingDirResolver.resolve(
                project(kind = ProjectWorkingDirKind.WORKSPACE, path = "../etc"),
                snapshot(workspaceRoot.absolutePath),
            ),
        )
        assertNull(
            ProjectWorkingDirResolver.resolve(
                project(kind = ProjectWorkingDirKind.NONE, path = "my-app"),
                snapshot(workspaceRoot.absolutePath),
            ),
        )
        assertNull(
            ProjectWorkingDirResolver.resolve(
                project(kind = ProjectWorkingDirKind.WORKSPACE, path = "  "),
                snapshot(workspaceRoot.absolutePath),
            ),
        )
    }

    @Test
    fun workingDirResolverMapsAndroidMountsAndStorage() {
        val workspaceRoot = tempFolder.newFolder("workspace")
        val androidDir = tempFolder.newFolder("android-projects")
        val nestedAndroid = File(androidDir, "mobile/eta").apply { mkdirs() }
        val mounts = listOf(SharedFolderMount(name = "code", sourcePath = androidDir.absolutePath))

        val mounted = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = nestedAndroid.absolutePath),
            snapshot(workspaceRoot.absolutePath, sharedMounts = mounts),
        )
        assertNotNull(mounted)
        assertEquals(nestedAndroid.absolutePath, mounted!!.androidCwd)
        assertEquals("/workspace/mounts/code/mobile/eta", mounted.linuxCwd)
        assertEquals(nestedAndroid, mounted.readableHostDir)

        val unmounted = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/data/local/custom/app"),
            snapshot(workspaceRoot.absolutePath),
        )
        assertNotNull(unmounted)
        assertEquals("/data/local/custom/app", unmounted!!.androidCwd)
        assertNull(unmounted.linuxCwd)

        val storage = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/storage/emulated/0/Projects/eta"),
            snapshot(workspaceRoot.absolutePath),
        )
        assertEquals("/storage/emulated/0/Projects/eta", storage!!.linuxCwd)

        // /sdcard：proot 归一到共享存储，chroot 保持原样。
        val sdcardProot = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/sdcard/Projects/eta"),
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.PROOT),
        )
        assertEquals("/storage/emulated/0/Projects/eta", sdcardProot!!.linuxCwd)
        val sdcardChroot = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/sdcard/Projects/eta"),
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.CHROOT),
        )
        assertEquals("/sdcard/Projects/eta", sdcardChroot!!.linuxCwd)
    }

    @Test
    fun workingDirResolverMapsHostWorkspaceOnlyForItsBackend() {
        val workspaceRoot = tempFolder.newFolder("workspace")

        // chroot：/data/local/tmp/eta/<dir> -> /workspace/<dir>，其他 /data/local/tmp 同路径。
        val chrootSnapshot = snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.CHROOT)
        val chrootLocal = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/data/local/tmp/eta/daily-chat/"),
            chrootSnapshot,
        )
        assertEquals("/data/local/tmp/eta/daily-chat", chrootLocal!!.androidCwd)
        assertEquals("/workspace/daily-chat", chrootLocal.linuxCwd)
        val chrootTmp = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/data/local/tmp/other-repo"),
            chrootSnapshot,
        )
        assertEquals("/data/local/tmp/other-repo", chrootTmp!!.linuxCwd)
        // chroot 下私有工作区未挂载进 Linux，不映射。
        val privateInChroot = ProjectWorkingDirResolver.resolve(
            project(
                kind = ProjectWorkingDirKind.ANDROID,
                path = File(workspaceRoot, "app").absolutePath,
            ),
            chrootSnapshot,
        )
        assertNull(privateInChroot!!.linuxCwd)

        // proot：私有工作区 -> /workspace；/data/local/tmp/eta 不映射。
        val prootSnapshot = snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.PROOT)
        val privateInProot = ProjectWorkingDirResolver.resolve(
            project(
                kind = ProjectWorkingDirKind.ANDROID,
                path = File(workspaceRoot, "app").absolutePath,
            ),
            prootSnapshot,
        )
        assertEquals("/workspace/app", privateInProot!!.linuxCwd)
        val etaInProot = ProjectWorkingDirResolver.resolve(
            project(kind = ProjectWorkingDirKind.ANDROID, path = "/data/local/tmp/eta/app"),
            prootSnapshot,
        )
        assertNull(etaInProot!!.linuxCwd)

        assertEquals(
            "/workspace/app",
            ProjectWorkingDirResolver.previewLinuxPathForAndroid(
                File(workspaceRoot, "app").absolutePath,
                prootSnapshot,
            ),
        )
        assertNull(
            ProjectWorkingDirResolver.previewLinuxPathForAndroid("relative/path", prootSnapshot),
        )
    }

    @Test
    fun instructionLoaderPrefersAgentsMdFallsBackToClaudeMdAndBlocksSymlinkEscape() {
        val dir = tempFolder.newFolder("repo")
        File(dir, "CLAUDE.md").writeText("Secondary guide")
        val fallback = ProjectInstructionLoader.load(dir)
        assertNotNull(fallback)
        assertEquals("CLAUDE.md", fallback!!.fileName)
        assertEquals("Secondary guide", fallback.content)
        assertFalse(fallback.truncated)

        File(dir, "AGENTS.md").writeText("Primary agents guide")
        val primary = ProjectInstructionLoader.load(dir)
        assertNotNull(primary)
        assertEquals("AGENTS.md", primary!!.fileName)
        assertEquals("Primary agents guide", primary.content)

        // 超长文件按字符预算截断。
        val truncatedDir = tempFolder.newFolder("repo-long")
        File(truncatedDir, "AGENTS.md").writeText("A".repeat(200))
        val truncated = ProjectInstructionLoader.load(truncatedDir, maxChars = 64)
        assertNotNull(truncated)
        assertEquals(64, truncated!!.content.length)
        assertTrue(truncated.truncated)

        // 指向目录外的符号链接拒绝；指向目录内的符号链接可读。
        val escapeDir = tempFolder.newFolder("repo-escape")
        val secretOutside = tempFolder.newFile("secret.md").apply { writeText("TOP_SECRET") }
        Files.createSymbolicLink(File(escapeDir, "AGENTS.md").toPath(), secretOutside.toPath())
        assertNull(ProjectInstructionLoader.load(escapeDir))

        val insideDir = tempFolder.newFolder("repo-inside")
        val realGuide = File(insideDir, "guide-real.md").apply { writeText("Inside guide") }
        Files.createSymbolicLink(File(insideDir, "AGENTS.md").toPath(), realGuide.toPath())
        val inside = ProjectInstructionLoader.load(insideDir)
        assertNotNull(inside)
        assertEquals("Inside guide", inside!!.content)
    }

    @Test
    fun androidAnchorFallsBackToPrivateWorkspaceForUserOutsideRoots() {
        val workspaceRoot = tempFolder.newFolder("files", "terminal-user", "workspace")
        val workspacePath = workspaceRoot.absolutePath

        // root 原样；user 在三根外回退私有工作区。
        assertEquals(
            "/data/local/tmp/eta/app",
            ProjectWorkingDirResolver.resolveAndroidAnchor(
                "/data/local/tmp/eta/app", "root", workspacePath,
            ),
        )
        assertEquals(
            workspacePath,
            ProjectWorkingDirResolver.resolveAndroidAnchor(
                "/data/local/tmp/eta/app", "user", workspacePath,
            ),
        )
        assertEquals(
            workspacePath,
            ProjectWorkingDirResolver.resolveAndroidAnchor(
                "/data/local/custom/app", "user", workspacePath,
            ),
        )
        // 三根内保持项目目录：私有工作区子目录、proot 同级、共享存储。
        val privateSub = File(workspaceRoot, "app").absolutePath
        assertEquals(
            privateSub,
            ProjectWorkingDirResolver.resolveAndroidAnchor(privateSub, "user", workspacePath),
        )
        val prootSub = File(workspaceRoot.parentFile, "proot/alpine").absolutePath
        assertEquals(
            prootSub,
            ProjectWorkingDirResolver.resolveAndroidAnchor(prootSub, "user", workspacePath),
        )
        assertEquals(
            "/storage/emulated/0/Projects/eta",
            ProjectWorkingDirResolver.resolveAndroidAnchor(
                "/storage/emulated/0/Projects/eta", "user", workspacePath,
            ),
        )
        assertNull(ProjectWorkingDirResolver.resolveAndroidAnchor(null, "user", workspacePath))
        assertNull(ProjectWorkingDirResolver.resolveAndroidAnchor(" ", "root", workspacePath))
    }

    @Test
    fun shouldAutoCreateDirOnlyCoversWorkspaceTrees() {
        val workspaceRoot = tempFolder.newFolder("workspace")
        val workspacePath = workspaceRoot.canonicalPath

        assertTrue(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/workspace", TerminalEnvironment.ALPINE, "root", workspacePath,
            ),
        )
        assertTrue(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/workspace/my-app/sub", TerminalEnvironment.ALPINE, "user", workspacePath,
            ),
        )
        assertFalse(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/root", TerminalEnvironment.ALPINE, "root", workspacePath,
            ),
        )
        assertTrue(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "$workspacePath/my-app", TerminalEnvironment.ANDROID, "user", workspacePath,
            ),
        )
        assertTrue(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/data/local/tmp/eta/my-app", TerminalEnvironment.ANDROID, "root", workspacePath,
            ),
        )
        assertFalse(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/data/local/tmp/eta/my-app", TerminalEnvironment.ANDROID, "user", workspacePath,
            ),
        )
        // ANDROID 项目目录不自动建。
        assertFalse(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/storage/emulated/0/Projects/eta",
                TerminalEnvironment.ANDROID,
                "root",
                workspacePath,
            ),
        )
        assertFalse(
            ProjectWorkingDirResolver.shouldAutoCreateDir(
                "/data/local/tmp/other-repo", TerminalEnvironment.ANDROID, "root", workspacePath,
            ),
        )
    }

    @Test
    fun projectRunContextBuildsStructuredGuidance() {
        val workspaceRoot = tempFolder.newFolder("ws-run")
        val repoDir = File(workspaceRoot, "demo").apply { mkdirs() }
        File(repoDir, "AGENTS.md").writeText("Use Kotlin idioms.")

        val demoProject = project(
            name = "Demo App",
            instructions = "Keep answers concise.",
            kind = ProjectWorkingDirKind.WORKSPACE,
            path = "demo",
        )
        val resolvedDir = ProjectWorkingDirResolver.resolve(
            demoProject,
            snapshot(workspaceRoot.absolutePath, LinuxExecutionBackend.PROOT),
        )
        val guide = ProjectInstructionLoader.load(resolvedDir?.readableHostDir)
        val runContext = ProjectRunContext(
            project = demoProject,
            workingDir = resolvedDir,
            guide = guide,
        )

        val guidance = runContext.buildSystemGuidance()
        assertTrue(guidance.contains("Demo App"))
        assertTrue(guidance.contains("/workspace/demo"))
        assertTrue(guidance.contains("${workspaceRoot.absolutePath}/demo"))
        assertTrue(guidance.contains("identity=user"))
        assertTrue(guidance.contains("<project_instructions>"))
        assertTrue(guidance.contains("Keep answers concise."))
        assertTrue(guidance.contains("<project_guide file=\"AGENTS.md\">"))
        assertTrue(guidance.contains("Use Kotlin idioms."))

        // 无工作目录的纯主题项目只注入名称与说明。
        val topicContext = ProjectRunContext(
            project = project(name = "Reading", instructions = "Summarize weekly."),
            workingDir = null,
            guide = null,
        )
        val topicGuidance = topicContext.buildSystemGuidance()
        assertTrue(topicGuidance.contains("Reading"))
        assertTrue(topicGuidance.contains("Summarize weekly."))
        assertFalse(topicGuidance.contains("工作目录"))
    }
}
