package io.github.mangi.eta.data.db

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationEntity::class,
        ConversationContextCheckpointEntity::class,
        ConversationMessageEntity::class,
        ConversationStateEntity::class,
        ConversationFolderEntity::class,
        ProviderEntity::class,
        ProviderModelEntity::class,
        RuntimeResultEntity::class,
        RuntimeArchiveRunEntity::class,
        RuntimeArchiveEventEntity::class,
        RuntimeInFlightRunEntity::class,
        RuntimeInFlightEventEntity::class,
        SkillRegistryEntity::class,
        McpServerEntity::class,
        SubAgentRunEntity::class,
        ConversationTodoEntity::class,
        ScheduledTaskEntity::class,
        ScheduledTaskRunEntity::class,
        MindPulseWatermarkEntity::class,
        MindTombstoneEntity::class,
        ProjectEntity::class,
    ],
    version = 41,
    exportSchema = false,
)
internal abstract class EtaDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun providerDao(): ProviderDao
    abstract fun runtimeRunDao(): RuntimeRunDao
    abstract fun skillDao(): SkillDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun subAgentRunDao(): SubAgentRunDao
    abstract fun conversationTodoDao(): ConversationTodoDao
    abstract fun scheduledTaskDao(): ScheduledTaskDao
    abstract fun mindPulseDao(): MindPulseDao
    abstract fun projectDao(): ProjectDao

    companion object {
        @Volatile
        private var instance: EtaDatabase? = null

        fun get(context: Context): EtaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EtaDatabase::class.java,
                    "eta.db",
                )
                    .addMigrations(
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                        MIGRATION_20_21,
                        MIGRATION_21_22,
                        MIGRATION_22_23,
                        MIGRATION_23_24,
                        MIGRATION_24_25,
                        MIGRATION_25_26,
                        MIGRATION_26_27,
                        MIGRATION_27_28,
                        MIGRATION_28_29,
                        MIGRATION_29_30,
                        MIGRATION_30_31,
                        MIGRATION_31_32,
                        MIGRATION_32_33,
                        MIGRATION_33_34,
                        MIGRATION_34_35,
                        MIGRATION_35_36,
                        MIGRATION_36_37,
                        MIGRATION_37_38,
                        MIGRATION_38_39,
                        MIGRATION_39_40,
                        MIGRATION_40_41,
                    )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }

        @VisibleForTesting
        internal fun closeForTests() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        internal val MIGRATION_28_29 = Migration(28, 29) { database ->
            database.execSQL("ALTER TABLE conversation_context_checkpoints ADD COLUMN cloud_usage_json TEXT NOT NULL DEFAULT ''")
        }

        internal val MIGRATION_6_7 = Migration(6, 7) { database ->
            database.execSQL(
                "ALTER TABLE runtime_results ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_16_17 = Migration(16, 17) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mcp_servers (" +
                    "id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "url TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "protocol_mode TEXT NOT NULL, " +
                    "authorization_type TEXT NOT NULL, " +
                    "tools_json TEXT NOT NULL, " +
                    "enabled_tool_names_json TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "sort_order INTEGER NOT NULL, " +
                    "last_refreshed_at INTEGER, " +
                    "last_protocol_version TEXT, " +
                    "PRIMARY KEY(id))"
            )
        }

        internal val MIGRATION_17_18 = Migration(17, 18) { database ->
            database.execSQL("ALTER TABLE mcp_servers ADD COLUMN tools_expire_at INTEGER")
        }

        internal val MIGRATION_18_19 = Migration(18, 19) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN preferred_reasoning_effort TEXT"
            )
        }

        internal val MIGRATION_19_20 = Migration(19, 20) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN folder_id TEXT NOT NULL DEFAULT ''"
            )
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_folders (" +
                    "id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "sort_index INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(id))"
            )
        }

        internal val MIGRATION_20_21 = Migration(20, 21) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN provider_id TEXT NOT NULL DEFAULT ''"
            )
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN model_id TEXT NOT NULL DEFAULT ''"
            )
        }

        internal val MIGRATION_21_22 = Migration(21, 22) { database ->
            rebuildModelProvidersWithBalanceOption(database)
        }

        internal val MIGRATION_23_24 = Migration(23, 24) { database ->
            database.execSQL("ALTER TABLE provider_models ADD COLUMN vision_override INTEGER")
            // Older versions mixed user choices and remote metadata in attachment.
            // Preserve existing explicit values; resetting automatic clears only the new override.
            database.execSQL("UPDATE provider_models SET vision_override = attachment WHERE attachment IS NOT NULL")
        }

        internal val MIGRATION_24_25 = Migration(24, 25) { database ->
            if (!tableHasColumn(database, "model_providers", "auth_mode")) {
                database.execSQL(
                    "ALTER TABLE model_providers ADD COLUMN auth_mode TEXT NOT NULL DEFAULT 'api_key'",
                )
            }
        }

        // Version 29 existed in two development lines. Preserve either receipt type.
        internal val MIGRATION_31_32 = Migration(31, 32) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN has_completion_marker INTEGER NOT NULL DEFAULT 0")
            /** 子代理消耗样本：滑动窗口数据，只用于同档位预算估算。 */
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS sub_agent_runs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "scope TEXT NOT NULL, " +
                    "tokens INTEGER NOT NULL, " +
                    "rounds INTEGER NOT NULL, " +
                    "ok INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL)"
            )
        }

        /** 上游 v5.3.6 新增：会话完成标记（未读完成圆环）。设备旧库已在我方 32 上，需要独立补这一列。 */
        internal val MIGRATION_32_33 = Migration(32, 33) { database ->
            if (!tableHasColumn(database, "conversations", "has_completion_marker")) {
                database.execSQL("ALTER TABLE conversations ADD COLUMN has_completion_marker INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 上游 v5.3.8：收敛历史超限事件行并标记不完整恢复。
         * 我方 v33 已被「会话完成标记」占用，故上游这段顺延为 33→34。
         * SQLite 未显式 CAST 时按字符计长，故统一 CAST AS BLOB 与 checkpoint 的 UTF-8 字节上限对齐。
         */
        internal val MIGRATION_33_34 = Migration(33, 34) { database ->
            if (!tableHasColumn(database, "runtime_inflight_runs", "recovery_incomplete")) {
                database.execSQL(
                    "ALTER TABLE runtime_inflight_runs ADD COLUMN " +
                        "recovery_incomplete INTEGER NOT NULL DEFAULT 0"
                )
            }
            if (tableHasColumn(database, "runtime_inflight_events", "event_json")) {
                database.execSQL(
                    "UPDATE runtime_inflight_runs SET recovery_incomplete = 1 " +
                        "WHERE run_id IN (" +
                        "SELECT run_id FROM runtime_inflight_events " +
                        "WHERE length(CAST(event_json AS BLOB)) > 65536)"
                )
                database.execSQL(
                    "UPDATE runtime_inflight_events SET event_json = " +
                        "'{\"__eta_checkpoint_skipped\":true}' " +
                        "WHERE length(CAST(event_json AS BLOB)) > 65536"
                )
            }
            if (tableHasColumn(database, "runtime_archive_events", "event_json")) {
                database.execSQL(
                    "UPDATE runtime_archive_events SET event_json = " +
                        "'{\"__eta_checkpoint_skipped\":true}' " +
                        "WHERE length(CAST(event_json AS BLOB)) > 65536"
                )
            }
        }

        /** 会话 Todo 清单：新增表与索引；会话删除时随外键 CASCADE 清理。 */
        internal val MIGRATION_34_35 = Migration(34, 35) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_todos (" +
                    "conversation_id TEXT NOT NULL, " +
                    "position INTEGER NOT NULL, " +
                    "content TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "priority TEXT NOT NULL, " +
                    "PRIMARY KEY(conversation_id, position), " +
                    "FOREIGN KEY(conversation_id) REFERENCES conversations(id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_conversation_todos_conversation_id " +
                    "ON conversation_todos (conversation_id)"
            )
        }

        /**
         * 单轮统计胶囊持久化：消息表新增一列存放耗时 JSON（token 用量已有既有列，不重复存）。
         * 可空列 + 先查列是否存在，旧记录读回 null，重复执行不会因列已存在而失败。
         */
        internal val MIGRATION_35_36 = Migration(35, 36) { database ->
            if (!tableHasColumn(database, "conversation_messages", "usage_timings_json")) {
                database.execSQL(
                    "ALTER TABLE conversation_messages ADD COLUMN usage_timings_json TEXT",
                )
            }
        }

        internal val MIGRATION_36_37 = Migration(36, 37) { database ->
            if (!tableHasColumn(database, "model_providers", "vertex_project")) {
                database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_project TEXT NOT NULL DEFAULT ''")
            }
            if (!tableHasColumn(database, "model_providers", "vertex_location")) {
                database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_location TEXT NOT NULL DEFAULT 'global'")
            }
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_tasks (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "prompt TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "trigger_kind TEXT NOT NULL, " +
                    "schedule_json TEXT NOT NULL, " +
                    "misfire_policy TEXT NOT NULL, " +
                    "misfire_window_minutes INTEGER NOT NULL, " +
                    "quiet_hours_json TEXT NOT NULL, " +
                    "delivery_mode TEXT NOT NULL, " +
                    "session_mode TEXT NOT NULL, " +
                    "dedicated_conversation_key TEXT, " +
                    "model_id TEXT, " +
                    "reasoning_effort TEXT, " +
                    "capabilities_json TEXT NOT NULL, " +
                    "timeout_seconds INTEGER NOT NULL, " +
                    "memo TEXT NOT NULL, " +
                    "memo_updated_at INTEGER NOT NULL, " +
                    "next_run_at INTEGER, " +
                    "last_run_at INTEGER, " +
                    "last_status TEXT, " +
                    "last_summary TEXT NOT NULL, " +
                    "consecutive_failures INTEGER NOT NULL, " +
                    "auto_disabled_reason TEXT, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_tasks_enabled_next_run_at " +
                    "ON scheduled_tasks (enabled, next_run_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_task_runs (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "task_id TEXT NOT NULL, " +
                    "trigger_source TEXT NOT NULL, " +
                    "scheduled_for_at INTEGER, " +
                    "started_at INTEGER NOT NULL, " +
                    "finished_at INTEGER, " +
                    "status TEXT NOT NULL, " +
                    "summary TEXT NOT NULL, " +
                    "notified INTEGER NOT NULL, " +
                    "archive_conversation_key TEXT, " +
                    "model_label TEXT NOT NULL, " +
                    "FOREIGN KEY(task_id) REFERENCES scheduled_tasks(id) ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_task_id_started_at " +
                    "ON scheduled_task_runs (task_id, started_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_status " +
                    "ON scheduled_task_runs (status)"
            )
        }

        internal val MIGRATION_37_38 = Migration(37, 38) { database ->
            if (!tableHasColumn(database, "scheduled_tasks", "show_running_notification")) {
                database.execSQL(
                    "ALTER TABLE scheduled_tasks ADD COLUMN show_running_notification INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal val MIGRATION_38_39 = Migration(38, 39) { database ->
            if (!tableHasColumn(database, "provider_models", "max_output_tokens")) {
                database.execSQL(
                    "ALTER TABLE provider_models ADD COLUMN max_output_tokens INTEGER",
                )
            }
            if (!tableHasColumn(database, "provider_models", "max_output_tokens_override")) {
                database.execSQL(
                    "ALTER TABLE provider_models ADD COLUMN max_output_tokens_override INTEGER",
                )
            }
        }

/**
         * Mind 后台脉搏（阶段 2a）：新增采集水位线与遗忘墓碑两表。
         * 只加表不改既有结构；开关默认关，升级后无任何后台行为变化。
         */
        internal val MIGRATION_39_40 = Migration(39, 40) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mind_pulse_watermarks (" +
                    "assistant_id TEXT NOT NULL, " +
                    "conversation_id TEXT NOT NULL, " +
                    "last_message_id TEXT NOT NULL, " +
                    "last_sort_index INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(assistant_id, conversation_id))"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_pulse_watermarks_assistant_id " +
                    "ON mind_pulse_watermarks (assistant_id)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mind_tombstones (" +
                    "assistant_id TEXT NOT NULL, " +
                    "fingerprint TEXT NOT NULL, " +
                    "scope TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "expires_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(assistant_id, fingerprint))"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_tombstones_assistant_id_expires_at " +
                    "ON mind_tombstones (assistant_id, expires_at)"
            )
        }

        /**
         * 项目分组（上游 c092c8f0，我方顺延为 40→41）：新增 projects 表，
         * conversations 加可空 project_id 与索引。全部幂等：重复执行不报错、不丢数据。
         * project_id 无外键，删除项目时由 ProjectDao.deleteAndDetach 显式解绑会话。
         */
        internal val MIGRATION_40_41 = Migration(40, 41) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS projects (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "instructions TEXT NOT NULL, " +
                    "working_dir_kind TEXT NOT NULL DEFAULT 'none', " +
                    "working_dir_path TEXT, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL)"
            )
            if (!tableHasColumn(database, "conversations", "project_id")) {
                database.execSQL("ALTER TABLE conversations ADD COLUMN project_id TEXT")
            }
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_conversations_project_id " +
                    "ON conversations (project_id)"
            )
        }

        internal val MIGRATION_30_31 = Migration(30, 31) { database ->
            database.execSQL(
                "ALTER TABLE model_providers ADD COLUMN session_gateway_json TEXT NOT NULL DEFAULT ''"
            )
        }

        internal val MIGRATION_29_30 = Migration(29, 30) { database ->
            fun addColumnIfMissing(table: String, column: String, definition: String) {
                if (!tableHasColumn(database, table, column)) {
                    database.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
                }
            }
            addColumnIfMissing("conversation_context_checkpoints", "cloud_usage_json", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing("runtime_results", "virtual_delivery_completed", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing("runtime_archive_runs", "virtual_delivery_completed", "INTEGER NOT NULL DEFAULT 0")
        }

        internal val MIGRATION_27_28 = Migration(27, 28) { database ->
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN generated_at_millis INTEGER")
        }

        internal val MIGRATION_26_27 = Migration(26, 27) { database ->
            database.execSQL("ALTER TABLE model_providers ADD COLUMN responses_strip_reasoning_status INTEGER NOT NULL DEFAULT 0")
        }

        internal val MIGRATION_25_26 = Migration(25, 26) { database ->
            if (!tableHasColumn(database, "conversations", "assistant_id")) {
                database.execSQL(
                    "ALTER TABLE conversations ADD COLUMN assistant_id TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        internal val MIGRATION_22_23 = Migration(22, 23) { database ->
            rebuildModelProvidersWithBalanceOption(database)
        }

        private fun tableHasColumn(database: SupportSQLiteDatabase, table: String, column: String): Boolean =
            database.query("PRAGMA table_info($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                generateSequence { if (cursor.moveToNext()) cursor else null }
                    .any { it.getString(nameIndex) == column }
            }

        private fun rebuildModelProvidersWithBalanceOption(database: SupportSQLiteDatabase) {
            val hasBalance = tableHasColumn(database, "model_providers", "balance_option_json")
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS model_providers_new (" +
                    "id TEXT NOT NULL, " +
                    "type TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "base_url TEXT NOT NULL, " +
                    "api_key TEXT NOT NULL, " +
                    "is_enabled INTEGER NOT NULL, " +
                    "is_built_in INTEGER NOT NULL, " +
                    "sort_order INTEGER NOT NULL, " +
                    "system_prompt TEXT, " +
                    "custom_headers_json TEXT NOT NULL, " +
                    "custom_body_json TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "endpoint_mode TEXT NOT NULL, " +
                    "hosted_web_search_enabled INTEGER NOT NULL DEFAULT 0, " +
                    "anthropic_version TEXT NOT NULL, " +
                    "balance_option_json TEXT NOT NULL DEFAULT '{}', " +
                    "PRIMARY KEY(id))"
            )
            if (hasBalance) {
                database.execSQL(
                    "INSERT INTO model_providers_new (" +
                        "id, type, name, base_url, api_key, is_enabled, is_built_in, " +
                        "sort_order, system_prompt, custom_headers_json, custom_body_json, " +
                        "created_at, endpoint_mode, hosted_web_search_enabled, " +
                        "anthropic_version, balance_option_json) " +
                        "SELECT id, type, name, base_url, api_key, is_enabled, is_built_in, " +
                        "sort_order, system_prompt, custom_headers_json, custom_body_json, " +
                        "created_at, endpoint_mode, hosted_web_search_enabled, " +
                        "anthropic_version, COALESCE(NULLIF(balance_option_json, ''), '{}') " +
                        "FROM model_providers"
                )
            } else {
                database.execSQL(
                    "INSERT INTO model_providers_new (" +
                        "id, type, name, base_url, api_key, is_enabled, is_built_in, " +
                        "sort_order, system_prompt, custom_headers_json, custom_body_json, " +
                        "created_at, endpoint_mode, hosted_web_search_enabled, " +
                        "anthropic_version, balance_option_json) " +
                        "SELECT id, type, name, base_url, api_key, is_enabled, is_built_in, " +
                        "sort_order, system_prompt, custom_headers_json, custom_body_json, " +
                        "created_at, endpoint_mode, hosted_web_search_enabled, " +
                        "anthropic_version, '{}' FROM model_providers"
                )
            }
            database.execSQL("DROP TABLE model_providers")
            database.execSQL("ALTER TABLE model_providers_new RENAME TO model_providers")
        }

        internal val MIGRATION_7_8 = Migration(7, 8) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "applied_runtime_run_ids_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_8_9 = Migration(8, 9) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'"
            )
            database.execSQL(
                "UPDATE provider_models SET source = 'catalog' WHERE is_built_in = 1"
            )
            // 旧版“添加自定义模型”会在打开编辑框时提前落下一条空记录。
            database.execSQL("DELETE FROM provider_models WHERE TRIM(model_id) = ''")
            // 只清理由旧版“新建对话”产生、且用户从未真正使用或命名过的占位记录。
            database.execSQL(
                "DELETE FROM conversations " +
                    "WHERE title = '新对话' " +
                    "AND TRIM(history_json) = '[]' " +
                    "AND TRIM(applied_runtime_run_ids_json) = '[]' " +
                    "AND NOT EXISTS (" +
                    "SELECT 1 FROM conversation_messages " +
                    "WHERE conversation_messages.conversation_id = conversations.id)"
            )
            database.execSQL(
                "DELETE FROM conversation_state WHERE selected_conversation_id NOT IN " +
                    "(SELECT id FROM conversations)"
            )
        }

        internal val MIGRATION_9_10 = Migration(9, 10) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "reasoning_effort TEXT NOT NULL DEFAULT 'default'"
            )
            database.execSQL(
                "UPDATE conversations SET reasoning_effort = " +
                    "CASE WHEN thinking_enabled = 1 THEN 'default' ELSE 'off' END"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_10_11 = Migration(10, 11) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_context_checkpoints (" +
                    "conversation_id TEXT NOT NULL, " +
                    "history_json TEXT NOT NULL, " +
                    "PRIMARY KEY(conversation_id), " +
                    "FOREIGN KEY(conversation_id) REFERENCES conversations(id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "INSERT INTO conversation_context_checkpoints (conversation_id, history_json) " +
                    "SELECT id, CASE " +
                    "WHEN length(CAST(history_json AS BLOB)) <= 131072 THEN history_json " +
                    "ELSE '[]' END FROM conversations"
            )
            // 会话列表不再使用旧字段；及时清空可保证旧版留下的超大行不会继续占用数据库。
            database.execSQL("UPDATE conversations SET history_json = '[]'")
        }

        internal val MIGRATION_11_12 = Migration(11, 12) { database ->
            database.execSQL(
                "ALTER TABLE conversation_messages ADD COLUMN " +
                    "is_edited INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_12_13 = Migration(12, 13) { database ->
            database.execSQL(
                "ALTER TABLE model_providers ADD COLUMN " +
                    "hosted_web_search_enabled INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_13_14 = Migration(13, 14) { database ->
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN " +
                    "user_image_previews_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_14_15 = Migration(14, 15) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN context_window_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN reasoning_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_override_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_15_16 = Migration(15, 16) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_runs (" +
                    "run_id TEXT NOT NULL, " +
                    "owner_instance_id TEXT NOT NULL, " +
                    "handoff_id TEXT NOT NULL, " +
                    "handoff_source TEXT NOT NULL, " +
                    "handoff_payload TEXT NOT NULL, " +
                    "dismiss_entry_surface INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(run_id))"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_events (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "run_id TEXT NOT NULL, " +
                    "sort_index INTEGER NOT NULL, " +
                    "event_json TEXT NOT NULL, " +
                    "FOREIGN KEY(run_id) REFERENCES runtime_inflight_runs(run_id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_runtime_inflight_events_run_id " +
                    "ON runtime_inflight_events(run_id)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS " +
                    "index_runtime_inflight_events_run_id_sort_index " +
                    "ON runtime_inflight_events(run_id, sort_index)"
            )
        }
    }
}
