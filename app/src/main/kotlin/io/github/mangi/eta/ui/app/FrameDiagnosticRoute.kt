package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.components.FrameDiagnosticPage
import io.github.mangi.eta.ui.navigation.AppRoute

/** Exhaustive mapping intentionally ignores all route payloads. */
internal fun AppRoute.frameDiagnosticPage(): FrameDiagnosticPage = when (this) {
    AppRoute.Home -> FrameDiagnosticPage.Home
    AppRoute.Chat -> FrameDiagnosticPage.Chat
    AppRoute.Browser -> FrameDiagnosticPage.Browser
    AppRoute.Terminal -> FrameDiagnosticPage.Terminal
    AppRoute.Tools -> FrameDiagnosticPage.Tools
    AppRoute.AgentTaskPreference -> FrameDiagnosticPage.AgentTaskPreference
    AppRoute.VirtualDisplayRecovery -> FrameDiagnosticPage.AgentTaskPreference
    AppRoute.Haptics -> FrameDiagnosticPage.Haptics
    AppRoute.Skills -> FrameDiagnosticPage.Skills
    AppRoute.Permissions -> FrameDiagnosticPage.Permissions
    AppRoute.SystemEnhance -> FrameDiagnosticPage.SystemEnhance
    AppRoute.AssistantTakeover -> FrameDiagnosticPage.Settings
    AppRoute.Settings -> FrameDiagnosticPage.Settings
    // 设置二级页（Number444 移植）：都从设置首页拆出，诊断归属统一按 Settings。
    AppRoute.SettingsGeneral -> FrameDiagnosticPage.Settings
    AppRoute.SettingsModel -> FrameDiagnosticPage.Settings
    AppRoute.SettingsTools -> FrameDiagnosticPage.Settings
    AppRoute.SettingsExtensions -> FrameDiagnosticPage.Settings
    AppRoute.SpeechSettings -> FrameDiagnosticPage.VoiceSettings
    AppRoute.TtsSettings -> FrameDiagnosticPage.VoiceSettings
    AppRoute.VoiceSettings -> FrameDiagnosticPage.VoiceSettings
    AppRoute.AuxiliaryVision -> FrameDiagnosticPage.AuxiliaryVision
    AppRoute.WebToolsSettings -> FrameDiagnosticPage.Settings
    AppRoute.TitleModel -> FrameDiagnosticPage.TitleModel
    AppRoute.ErrorReconnectSettings -> FrameDiagnosticPage.ErrorReconnectSettings
    AppRoute.SubAgents -> FrameDiagnosticPage.SubAgents
    AppRoute.VoiceModeSettings -> FrameDiagnosticPage.VoiceSettings
    AppRoute.AppearanceSettings -> FrameDiagnosticPage.AppearanceSettings
    AppRoute.DataBackup -> FrameDiagnosticPage.DataBackup
    AppRoute.Memory -> FrameDiagnosticPage.Memory
    AppRoute.LinuxEnvironment -> FrameDiagnosticPage.LinuxEnvironment
    AppRoute.SharedFolders -> FrameDiagnosticPage.SharedFolders
    AppRoute.Workspace -> FrameDiagnosticPage.Workspace
    AppRoute.SessionWorkbench -> FrameDiagnosticPage.Workspace
    is AppRoute.LinuxFiles -> FrameDiagnosticPage.LinuxFiles
    AppRoute.ModelProviders -> FrameDiagnosticPage.ModelProviders
    AppRoute.McpServers -> FrameDiagnosticPage.McpServers
    is AppRoute.McpServerDetail -> FrameDiagnosticPage.McpServerDetail
    AppRoute.McpServerHost -> FrameDiagnosticPage.McpServers
    AppRoute.McpServerCalls -> FrameDiagnosticPage.McpServers
    is AppRoute.ModelProviderDetail -> FrameDiagnosticPage.ModelProviderDetail
    is AppRoute.ModelProviderAuthMethod -> FrameDiagnosticPage.ModelProviderAuthMethod
    is AppRoute.ModelProviderNew -> FrameDiagnosticPage.ModelProviderNew
    AppRoute.ContextCompression -> FrameDiagnosticPage.ContextCompression
    is AppRoute.Assistants -> FrameDiagnosticPage.Assistants
    is AppRoute.AssistantEdit -> FrameDiagnosticPage.AssistantEdit
    AppRoute.UsageStats -> FrameDiagnosticPage.UsageStats
    AppRoute.ManageChats -> FrameDiagnosticPage.ManageChats
    AppRoute.ImageGenSettings -> FrameDiagnosticPage.Settings
    AppRoute.ImageGenGallery -> FrameDiagnosticPage.Settings
    AppRoute.ScheduledTasks -> FrameDiagnosticPage.Settings
    is AppRoute.ScheduledTaskDetail -> FrameDiagnosticPage.Settings
    is AppRoute.ScheduledTaskEditor -> FrameDiagnosticPage.Settings
}
