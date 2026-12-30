package io.github.mangi.eta.data.repository

import io.github.mangi.eta.data.db.ProjectEntity
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.model.toDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectRepositoryTest {
    @Test
    fun normalizeWorkspaceRelativePathAcceptsWorkspaceForms() {
        assertEquals(".", ProjectRepository.normalizeWorkspaceRelativePath("/workspace"))
        assertEquals(".", ProjectRepository.normalizeWorkspaceRelativePath("/workspace/"))
        assertEquals("eta-demo", ProjectRepository.normalizeWorkspaceRelativePath("/workspace/eta-demo"))
        assertEquals("eta-demo", ProjectRepository.normalizeWorkspaceRelativePath("eta-demo"))
        assertEquals("a/b", ProjectRepository.normalizeWorkspaceRelativePath("./a//b/"))
        assertEquals(".", ProjectRepository.normalizeWorkspaceRelativePath("."))
    }

    @Test
    fun normalizeWorkspaceRelativePathRejectsEscapesAndAbsolutePaths() {
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath(""))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("   "))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("/etc/passwd"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("../outside"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("a/../../b"))
        assertNull(ProjectRepository.normalizeWorkspaceRelativePath("a\nb"))
    }

    @Test
    fun suggestWorkspaceSlugKeepsAsciiAndFallsBackForCjk() {
        assertEquals("my-project", ProjectRepository.suggestWorkspaceSlug("My Project"))
        assertEquals("eta_demo-2", ProjectRepository.suggestWorkspaceSlug("eta_demo 2"))
        assertTrue(ProjectRepository.suggestWorkspaceSlug("学习项目").startsWith("project-"))
        assertTrue(ProjectRepository.suggestWorkspaceSlug("").startsWith("project-"))
    }

    @Test
    fun workingDirKindWireValuesRoundTrip() {
        assertEquals("none", ProjectWorkingDirKind.NONE.wireValue)
        assertEquals("workspace", ProjectWorkingDirKind.WORKSPACE.wireValue)
        assertEquals("android", ProjectWorkingDirKind.ANDROID.wireValue)
        assertEquals(ProjectWorkingDirKind.WORKSPACE, ProjectWorkingDirKind.fromWire(" Workspace "))
        assertEquals(ProjectWorkingDirKind.NONE, ProjectWorkingDirKind.fromWire("bogus"))
        assertEquals(ProjectWorkingDirKind.NONE, ProjectWorkingDirKind.fromWire(null))
    }

    @Test
    fun projectEntityRoundTripNormalizesMissingPathToNone() {
        val project = Project(
            id = "proj-1",
            name = "演示",
            instructions = "先读 README",
            workingDirKind = ProjectWorkingDirKind.WORKSPACE,
            workingDirPath = "eta-demo",
            createdAt = 1L,
            updatedAt = 2L,
        )
        assertTrue(project.hasWorkingDirectory)
        assertEquals("/workspace/eta-demo", project.displayWorkingDirLabel())
        assertEquals(project, project.toEntity().toDomain())

        val topicOnly = project.copy(
            workingDirKind = ProjectWorkingDirKind.NONE,
            workingDirPath = "eta-demo",
        )
        assertFalse(topicOnly.hasWorkingDirectory)
        assertNull(topicOnly.displayWorkingDirLabel())
        assertNull(topicOnly.toEntity().workingDirPath)

        val danglingKind = ProjectEntity(
            id = "proj-2",
            name = "无目录",
            workingDirKind = "workspace",
            workingDirPath = null,
            createdAt = 1L,
            updatedAt = 2L,
        ).toDomain()
        assertEquals(ProjectWorkingDirKind.NONE, danglingKind.workingDirKind)
        assertFalse(danglingKind.hasWorkingDirectory)

        val android = project.copy(
            workingDirKind = ProjectWorkingDirKind.ANDROID,
            workingDirPath = "/storage/emulated/0/Projects/app",
        )
        assertEquals("~/Storage/Projects/app", android.displayWorkingDirLabel())
        assertEquals(
            "/workspace",
            project.copy(workingDirPath = ".").displayWorkingDirLabel(),
        )
    }
}
