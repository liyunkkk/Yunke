package io.github.mangi.eta.agent.skill

import io.github.mangi.eta.data.db.EtaDatabase
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SkillRuntimeTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Before
    fun setUp() {
        EtaDatabase.closeForTests()
        RuntimeEnvironment.getApplication().deleteDatabase("eta.db")
    }

    @Test
    fun seedBuiltinSkillsDoesNotOverwriteExistingBuiltinData() {
        val skillsRoot = temporaryFolder.newFolder("skills")
        val service = SkillIndexService(
            context = RuntimeEnvironment.getApplication(),
            skillsRoot = skillsRoot,
        )
        service.seedBuiltinSkillsIfNeeded()
        val dataFile = File(skillsRoot, "skill-creator/data/notes.md")
        dataFile.parentFile?.mkdirs()
        dataFile.writeText("preserve existing data\n")

        // 模拟旧版本遗留的英文 SKILL.md，再次 seed 应同步为最新内置版本但不清除同目录数据。
        val skillFile = File(skillsRoot, "skill-creator/SKILL.md")
        skillFile.writeText("---\nname: skill-creator\ndescription: Old English copy.\n---\n")

        service.listSkillsForManagement(forceRefresh = true)

        assertEquals("preserve existing data\n", dataFile.readText())
        assertFalse(skillFile.readText().contains("Old English copy."))

        val userSkill = File(skillsRoot, "cache-probe/SKILL.md")
        userSkill.parentFile?.mkdirs()
        userSkill.writeText(
            """
            ---
            name: cache-probe
            description: Verify explicit index refresh.
            ---

            # Cache probe
            """.trimIndent()
        )

        assertFalse(service.listSkillsForManagement().any { it.id == "cache-probe" })
        assertTrue(
            service.listSkillsForManagement(forceRefresh = true).any { it.id == "cache-probe" }
        )
    }

    @Test
    fun seedBuiltinSkillsRemovesRetiredBuiltinsWithoutTouchingUserSkills() {
        val context = RuntimeEnvironment.getApplication()
        val skillsRoot = temporaryFolder.newFolder("retired-skills")
        val retiredDir = File(skillsRoot, "self-improving-agent").apply { mkdirs() }
        File(retiredDir, "SKILL.md").writeText("---\nname: self-improving-agent\ndescription: legacy\n---\n")
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            EtaDatabase.get(context).skillDao().upsertRegistryEntry(
                io.github.mangi.eta.data.db.SkillRegistryEntity(
                    skillId = "self-improving-agent",
                    enabled = false,
                    source = BUILTIN_SKILL_SOURCE,
                    installState = "installed",
                ),
            )
        }

        val service = SkillIndexService(context = context, skillsRoot = skillsRoot)
        val entries = service.listSkillsForManagement(forceRefresh = true)

        assertFalse(retiredDir.exists())
        assertTrue(entries.none { it.id == "self-improving-agent" })
        assertEquals(setOf("skill-creator", "skill-installer"), entries.map { it.id }.toSet())
    }

    @Test
    fun builtinSkillInstallerManifestAndFileHaveValidMetadata() {
        val workingDirectory = File(requireNotNull(System.getProperty("user.dir")))
        val assetsRoot = listOf(
            File(workingDirectory, "app/src/main/assets"),
            File(workingDirectory, "src/main/assets"),
        ).first { it.isDirectory }
        val manifest = JSONObject(File(assetsRoot, "builtin_skills/manifest.json").readText())
        val skills = manifest.getJSONArray("skills")
        val installer = (0 until skills.length())
            .map { skills.getJSONObject(it) }
            .single { it.getString("id") == "skill-installer" }

        assertTrue(installer.getString("description").isNotBlank())
        val parsed = SkillParser.parseSkillFile(File(assetsRoot, installer.getString("assetPath") + "/SKILL.md"))
        assertEquals("skill-installer", parsed?.frontmatter?.get("name"))
        assertTrue(parsed?.frontmatter?.get("description").orEmpty().isNotBlank())
    }

    @Test
    fun scanAndDeleteNeverFollowSkillDirectorySymlinkOutsideRoot() {
        val skillsRoot = temporaryFolder.newFolder("symlink-skills")
        val externalRoot = temporaryFolder.newFolder("external-skill")
        val externalSkill = File(externalRoot, "SKILL.md")
        externalSkill.writeText(
            "---\nname: external-skill\ndescription: Must remain outside.\n---\n"
        )
        val link = File(skillsRoot, "linked-skill")
        try {
            Files.createSymbolicLink(link.toPath(), externalRoot.toPath())
        } catch (error: Exception) {
            assumeNoException(error)
        }
        val service = SkillIndexService(
            context = RuntimeEnvironment.getApplication(),
            skillsRoot = skillsRoot,
        )

        val indexed = service.listSkillsForManagement(forceRefresh = true)

        assertFalse(indexed.any { it.id == "external-skill" })
        assertFalse(service.deleteSkill("external-skill"))
        assertTrue(externalSkill.isFile)
        assertTrue(externalSkill.readText().contains("Must remain outside"))
    }

    @Test
    fun scanRejectsSymlinkedSkillFileAndNormalDeleteUsesPrivateBackupFlow() {
        val skillsRoot = temporaryFolder.newFolder("delete-skills")
        val externalFile = File(temporaryFolder.newFolder("external-file"), "SKILL.md")
        externalFile.writeText(
            "---\nname: linked-file\ndescription: Must not be indexed.\n---\n"
        )
        val linkedRoot = File(skillsRoot, "linked-file").also { it.mkdirs() }
        try {
            Files.createSymbolicLink(File(linkedRoot, "SKILL.md").toPath(), externalFile.toPath())
        } catch (error: Exception) {
            assumeNoException(error)
        }
        val normalRoot = File(skillsRoot, "normal-user").also { it.mkdirs() }
        File(normalRoot, "SKILL.md").writeText(
            "---\nname: normal-user\ndescription: Delete this user Skill.\n---\n"
        )
        val externalDirectory = temporaryFolder.newFolder("delete-external-directory")
        val externalMarker = File(externalDirectory, "keep.txt").also {
            it.writeText("nested symlink target must survive")
        }
        try {
            Files.createSymbolicLink(
                File(normalRoot, "linked-external").toPath(),
                externalDirectory.toPath(),
            )
        } catch (error: Exception) {
            assumeNoException(error)
        }
        val service = SkillIndexService(
            context = RuntimeEnvironment.getApplication(),
            skillsRoot = skillsRoot,
        )

        val indexed = service.listSkillsForManagement(forceRefresh = true)

        assertFalse(indexed.any { it.id == "linked-file" })
        assertTrue(indexed.any { it.id == "normal-user" })
        assertTrue(service.deleteSkill("normal-user"))
        assertFalse(normalRoot.exists())
        assertTrue(externalFile.exists())
        assertTrue(externalMarker.isFile)
        assertEquals("nested symlink target must survive", externalMarker.readText())
        assertTrue(
            service.listSkillsForManagement(forceRefresh = true).none { it.id == "normal-user" }
        )
    }

    @Test
    fun builtinCleanupUnlinksDirectorySymlinkWithoutDeletingExternalContent() {
        val skillsRoot = temporaryFolder.newFolder("builtin-link-skills")
        val externalRoot = temporaryFolder.newFolder("builtin-link-external")
        val externalMarker = File(externalRoot, "SKILL.md").also {
            it.writeText("external content must survive")
        }
        val targetLink = File(skillsRoot, "skill-creator")
        try {
            Files.createSymbolicLink(targetLink.toPath(), externalRoot.toPath())
        } catch (error: Exception) {
            assumeNoException(error)
        }

        assertFalse(isSafeBuiltinSkillInstallation(targetLink))
        val deleted = deleteSkillPathWithoutFollowingLinks(skillsRoot, targetLink)

        assertTrue(deleted)
        assertFalse(Files.exists(targetLink.toPath(), LinkOption.NOFOLLOW_LINKS))
        assertTrue(externalMarker.isFile)
        assertEquals("external content must survive", externalMarker.readText())
    }

    @Test
    fun bindSkillsToAssistantRemovesDisabledCopies() {
        val context = RuntimeEnvironment.getApplication()
        val skillsRoot = File(context.filesDir, "skills").apply { mkdirs() }
        fun writeSkill(id: String): SkillIndexEntry {
            val dir = File(skillsRoot, id).apply { mkdirs() }
            File(dir, "SKILL.md").writeText(
                """
                ---
                name: $id
                description: Test skill $id.
                ---

                # $id
                """.trimIndent(),
            )
            return SkillIndexEntry(
                id = id,
                name = id,
                description = "Test skill $id.",
                rootPath = dir.absolutePath,
                skillFilePath = File(dir, "SKILL.md").absolutePath,
                hasScripts = false,
                hasReferences = false,
                hasAssets = false,
                hasEvals = false,
                installed = true,
            )
        }
        val alpha = writeSkill("alpha")
        val beta = writeSkill("beta")
        SkillRuntime.bindSkillsToAssistant(context, "asst-1", listOf(alpha, beta))
        val bound = SkillRuntime.visibleSkillsDirectory(context, "asst-1")
        assertTrue(File(bound, "alpha/SKILL.md").isFile)
        assertTrue(File(bound, "beta/SKILL.md").isFile)

        SkillRuntime.bindSkillsToAssistant(context, "asst-1", listOf(alpha))
        assertTrue(File(bound, "alpha/SKILL.md").isFile)
        assertFalse(File(bound, "beta").exists())
    }

    @Test
    fun bindSkillsSkipsPythonCacheAndKeepsScripts() {
        val context = RuntimeEnvironment.getApplication()
        val skillsRoot = File(context.filesDir, "skills").apply { mkdirs() }
        val dir = File(skillsRoot, "alpha").apply { mkdirs() }
        File(dir, "SKILL.md").writeText(
            """
            ---
            name: alpha
            description: Test skill alpha.
            ---

            # alpha
            """.trimIndent(),
        )
        File(dir, "scripts").mkdirs()
        File(dir, "scripts/client.py").writeText("print('ok')\n")
        File(dir, "scripts/__pycache__").mkdirs()
        File(dir, "scripts/__pycache__/client.cpython-314.pyc").writeBytes(byteArrayOf(1, 2, 3))
        val entry = SkillIndexEntry(
            id = "alpha",
            name = "alpha",
            description = "Test skill alpha.",
            rootPath = dir.absolutePath,
            skillFilePath = File(dir, "SKILL.md").absolutePath,
            hasScripts = true,
            hasReferences = false,
            hasAssets = false,
            hasEvals = false,
            installed = true,
        )

        SkillRuntime.bindSkillsToAssistant(context, "asst-1", listOf(entry))
        SkillRuntime.publishVisibleSkills(context, "asst-1", listOf(entry))

        val bound = SkillRuntime.visibleSkillsDirectory(context, "asst-1")
        val visible = SkillRuntime.visibleSkillsDirectory(context, "asst-1")
        assertTrue(File(bound, "alpha/SKILL.md").isFile)
        assertTrue(File(bound, "alpha/scripts/client.py").isFile)
        assertFalse(File(bound, "alpha/scripts/__pycache__").exists())
        assertTrue(File(visible, "alpha/scripts/client.py").isFile)
        assertFalse(File(visible, "alpha/scripts/__pycache__").exists())
    }

    @Test
    fun publishVisibleSkillsRemovesDisabledCopies() {
        val context = RuntimeEnvironment.getApplication()
        val skillsRoot = File(context.filesDir, "skills").apply { mkdirs() }
        fun writeSkill(id: String): SkillIndexEntry {
            val dir = File(skillsRoot, id).apply { mkdirs() }
            File(dir, "SKILL.md").writeText(
                """
                ---
                name: $id
                description: Test skill $id.
                ---

                # $id
                """.trimIndent(),
            )
            return SkillIndexEntry(
                id = id,
                name = id,
                description = "Test skill $id.",
                rootPath = dir.absolutePath,
                skillFilePath = File(dir, "SKILL.md").absolutePath,
                hasScripts = false,
                hasReferences = false,
                hasAssets = false,
                hasEvals = false,
                installed = true,
            )
        }
        val alpha = writeSkill("alpha")
        val beta = writeSkill("beta")
        SkillRuntime.publishVisibleSkills(context, "asst-1", listOf(alpha, beta))
        val visible = SkillRuntime.visibleSkillsDirectory(context, "asst-1")
        assertTrue(File(visible, "alpha/SKILL.md").isFile)
        assertTrue(File(visible, "beta/SKILL.md").isFile)
        assertTrue(File(skillsRoot, "beta/SKILL.md").isFile)

        SkillRuntime.publishVisibleSkills(context, "asst-1", listOf(alpha))
        assertTrue(File(visible, "alpha/SKILL.md").isFile)
        assertFalse(File(visible, "beta").exists())
        assertTrue(File(skillsRoot, "beta/SKILL.md").isFile)
    }


    @Test
    fun managementIndexIgnoresVisibleAndAssistantCopies() {
        val context = RuntimeEnvironment.getApplication()
        val skillsRoot = File(context.filesDir, "skills").apply { mkdirs() }
        fun writeSkill(dir: File, id: String) {
            dir.mkdirs()
            File(dir, "SKILL.md").writeText(
                """
                ---
                name: $id
                description: Test skill $id.
                ---

                # $id
                """.trimIndent(),
            )
        }
        writeSkill(File(skillsRoot, "alpha"), "alpha")
        writeSkill(File(skillsRoot, ".visible/alpha"), "alpha")
        writeSkill(File(skillsRoot, ".assistant/asst-1/alpha"), "alpha")
        val service = SkillIndexService(
            context = context,
            skillsRoot = skillsRoot,
        )

        val indexed = service.listSkillsForManagement(forceRefresh = true).filter { it.id == "alpha" }

        assertEquals(1, indexed.size)
        assertEquals(File(skillsRoot, "alpha").canonicalFile.absolutePath, indexed.single().rootPath)
    }

    @Test
    fun unreadableOrCorruptedUserSkillDoesNotBreakRuntimeAndRemainsDeletableInManagement() {
        val skillsRoot = temporaryFolder.newFolder("unreadable-user-skills")
        val healthyDir = File(skillsRoot, "healthy-skill").apply { mkdirs() }
        File(healthyDir, "SKILL.md").writeText(
            "---\nname: healthy-skill\ndescription: Healthy user skill.\n---\n\n# Healthy\n"
        )
        val corruptedDir = File(skillsRoot, "corrupted-skill").apply { mkdirs() }
        File(corruptedDir, "SKILL.md").writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00))

        val unreadableDir = File(skillsRoot, "unreadable-skill").apply { mkdirs() }
        val unreadableFile = File(unreadableDir, "SKILL.md").apply {
            writeText("---\nname: unreadable-skill\ndescription: Unreadable.\n---\n")
            setReadable(false, false)
        }
        val permissionEnforced = !unreadableFile.canRead()

        try {
            val service = SkillIndexService(
                context = RuntimeEnvironment.getApplication(),
                skillsRoot = skillsRoot,
            )

            val runtimeSkills = service.listInstalledSkills()
            assertTrue(runtimeSkills.any { it.id == "healthy-skill" && it.readable })
            assertFalse(runtimeSkills.any { it.id == "corrupted-skill" })
            if (permissionEnforced) {
                assertFalse(runtimeSkills.any { it.id == "unreadable-skill" })
            }

            val managementSkills = service.listSkillsForManagement(forceRefresh = true)
            val corruptedEntry = managementSkills.single { it.id == "corrupted-skill" }
            assertFalse(corruptedEntry.readable)
            assertFalse(corruptedEntry.enabled)
            assertTrue(
                runCatching { service.setSkillEnabled("corrupted-skill", true) }
                    .exceptionOrNull() is IllegalArgumentException,
            )
            assertTrue(service.deleteSkill("corrupted-skill"))
            assertFalse(corruptedDir.exists())

            if (permissionEnforced) {
                val unreadableEntry = managementSkills.single { it.id == "unreadable-skill" }
                assertFalse(unreadableEntry.readable)
                assertFalse(unreadableEntry.enabled)
                assertTrue(service.deleteSkill("unreadable-skill"))
                assertFalse(unreadableDir.exists())
            }
        } finally {
            unreadableFile.setReadable(true, false)
        }
    }

    @Test
    fun unreadableBuiltinSkillFileHealsViaUnlinkDuringSync() {
        val skillsRoot = temporaryFolder.newFolder("builtin-heal-skills")
        val service = SkillIndexService(
            context = RuntimeEnvironment.getApplication(),
            skillsRoot = skillsRoot,
        )
        service.seedBuiltinSkillsIfNeeded()

        val builtinFile = File(skillsRoot, "skill-creator/SKILL.md")
        builtinFile.writeText("tampered content")
        builtinFile.setReadable(false, false)
        builtinFile.setWritable(false, false)

        try {
            val entries = service.listSkillsForManagement(forceRefresh = true)
            val creator = entries.single { it.id == "skill-creator" }
            assertTrue(creator.readable)
            assertTrue(builtinFile.canRead())
            assertFalse(builtinFile.readText().contains("tampered content"))
            assertTrue(service.listInstalledSkills().any { it.id == "skill-creator" })
        } finally {
            builtinFile.setReadable(true, false)
            builtinFile.setWritable(true, false)
        }
    }
}
