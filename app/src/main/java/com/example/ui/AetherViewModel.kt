package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AetherApplication
import com.example.ai.AiCompletionResult
import com.example.ai.AiProviderType
import com.example.ai.DiscoveredModel
import com.example.ai.FallbackEvent
import com.example.ai.OllamaHostMode
import com.example.ai.ProviderTestResult
import com.example.ai.TaskComplexity
import com.example.automation.android.AetherForegroundService
import com.example.automation.android.AetherSyncWorker
import com.example.automation.android.AutomationTelemetryBus
import com.example.continuity.ResourceTelemetrySnapshot
import com.example.core.security.ApprovalCategory
import com.example.core.security.CompliancePolicyEngine
import com.example.core.security.PolicyVerdict
import com.example.core.security.PromptInjectionFirewall
import com.example.data.local.AgentEntity
import com.example.data.local.AgentMessageEntity
import com.example.data.local.ApiSlotEntity
import com.example.data.local.ApprovalRequestEntity
import com.example.data.local.AuditLogEntity
import com.example.data.local.BackupRecordEntity
import com.example.data.local.BenchmarkRunEntity
import com.example.data.local.BrowserHistoryEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ClientLeadEntity
import com.example.data.local.CycleRunEntity
import com.example.data.local.DigitalProductEntity
import com.example.data.local.FinanceEntryEntity
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.PlatformEntity
import com.example.data.local.ResearchCitationEntity
import com.example.data.local.SandboxProjectEntity
import com.example.data.local.SupportTicketEntity
import com.example.data.local.TaskEntity
import com.example.data.local.ToolRegistryEntity
import com.example.data.local.TraceSpanEntity
import com.example.data.network.CloudStatusResponse
import com.example.data.network.DiscoveredRepository
import com.example.data.preferences.AetherSettings
import com.example.orchestrator.ConsultationSessionResult
import com.example.paperclip.PaperclipAdapterType
import com.example.paperclip.PaperclipEngineClient
import com.example.paperclip.PaperclipOverview
import com.example.paperclip.PaperclipStatusDto
import com.example.paperclip.PaperclipWorkflowType
import com.example.protocol.McpToolDescriptor
import com.example.quality.AcceptanceSuiteReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class BrowserTabState(
    val id: String,
    val title: String,
    val url: String
)

data class AetherUiTransientState(
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val lastConsultation: ConsultationSessionResult? = null,
    val discoveredRepos: List<DiscoveredRepository> = emptyList(),
    val isResearchLoading: Boolean = false,
    val researchError: String? = null,
    val cloudStatus: CloudStatusResponse = CloudStatusResponse(
        reachable = false,
        serviceName = "Not Configured",
        workerActive = false,
        queueDepth = 0,
        details = "Deploy /backend and enter its URL in Settings to connect 24/7 cloud workers."
    ),
    val apiTestResults: Map<String, ProviderTestResult> = emptyMap(),
    val browserTabs: List<BrowserTabState> = listOf(
        BrowserTabState("tab_1", "Upwork", "https://www.upwork.com"),
        BrowserTabState("tab_2", "Hugging Face", "https://huggingface.co")
    ),
    val activeBrowserTabIndex: Int = 0,
    val resourceSnapshot: ResourceTelemetrySnapshot? = null,
    val acceptanceReport: AcceptanceSuiteReport? = null,
    val backupExportPreview: String? = null,
    val firewallTestResult: String? = null,
    val paperclipStatus: PaperclipStatusDto = PaperclipStatusDto(),
    val financialAuditReport: com.example.finance.FinancialAuditReport? = null,
    val financialCsvExport: String? = null,
    val diagnosticSummary: com.example.healing.DiagnosticSweepResult? = null,
    val installedApkInfo: com.example.upgrade.InstalledApkInfo? = null,
    val compatibilityReport: com.example.upgrade.UpdateCompatibilityReport? = null,
    val remoteUpdateResult: com.example.upgrade.RemoteUpdateCheckResult? = null,
    val githubRepoInfo: com.example.github.GitHubRepoInfo? = null,
    val requirementsItems: List<com.example.ceo.RequirementItem> = emptyList(),
    val requirementsAuditSummary: String? = null,
    val runtimeReleaseComparison: com.example.upgrade.RuntimeReleaseComparisonResult? = null,
    val tokenVerificationMessage: String? = null,
    val tokenVerificationSuccess: Boolean? = null,
    val runFailureSummary: com.example.github.GitHubRunFailureSummary? = null,
    val openPullRequests: List<com.example.github.GitHubPullRequestDto> = emptyList(),
    val proposedPrResult: com.example.github.GitHubPullRequestResult? = null,
    val inspectedSourceFile: com.example.github.GitHubFileContentResult? = null,
    val releaseInfoFetchMessage: String? = null,
    val financialPdfExportPath: String? = null,
    val lastProviderDiagnostic: com.example.finance.ProviderDiagnosticResult? = null
)

class AetherViewModel constructor(
    application: Application
) : AndroidViewModel(application) {

    private val app = application as AetherApplication
    private val dao = app.database.dao()
    private val vault = app.vault
    private val ai = app.aiGateway
    private val ceo = app.ceoOrchestrator
    private val researchClient = app.researchClient
    private val cloudClient = app.cloudClient
    private val settingsStore = app.settingsStore
    private val mcpBus = app.mcpBus
    private val resourceMonitor = app.resourceMonitor
    private val backupManager = app.backupManager
    private val devSandbox = app.devSandbox
    private val benchmarkRunner = app.benchmarkRunner
    private val cycleEngine = app.cycleEngine
    private val acceptanceSuite = app.acceptanceSuite
    private val paperclipCoordinator = app.paperclipCoordinator
    private val financialAuditor = app.financialAuditor
    private val providerClient = com.example.finance.PaymentProviderClient(vault)
    private val selfHealing = app.selfHealingEngine
    private val marketResearch = app.marketResearchEngine
    private val githubClient = app.githubClient
    private val requirementsManager = app.requirementsManager
    private val toolRegistry = app.toolRegistryManager
    val dramaEngine = app.mmDramaEngine
    val adsEngine = app.mmAdsEngine
    val reviewEngine = app.mmReviewEngine
    val discoveryEngine = app.mmDiscoveryEngine
    val countryEngine = app.mmCountryEngine
    val profitEngine = app.mmProfitEngine
    val mmAccountManager = app.mmAccountManager
    val mmCeoOrchestrator = app.mmCeoOrchestrator
    val mmCategoryRegistry = app.mmCategoryRegistry
    val mmVerificationEngine = app.mmVerificationEngine
    val mmGlobalDiscoveryEngine = app.mmGlobalDiscoveryEngine
    val mmProfitRankingEngine = app.mmProfitRankingEngine
    val mmWorkExecutionEngine = app.mmWorkExecutionEngine
    val mmExpansionV2Engine = app.mmExpansionV2Engine
    val mmExpansionV3Engine = app.mmExpansionV3Engine

    val dramaTasks: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixDramaTaskEntity>> = dao.observeDramaTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adTasks: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixAdTaskEntity>> = dao.observeAdTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val reviewOpportunities: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixReviewOpportunityEntity>> = dao.observeReviewOpportunities()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val globalPlatforms: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixGlobalPlatformEntity>> = dao.observeGlobalPlatforms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val moneyMatrixAccounts: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixAccountEntity>> = dao.observeMoneyMatrixAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val moneyMatrixReports: StateFlow<List<com.example.moneymatrix.data.MoneyMatrixReportEntity>> = dao.observeMoneyMatrixReports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val globalCategories: StateFlow<List<com.example.moneymatrix.data.GlobalCategoryEntity>> = dao.observeGlobalCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val discoveredOpportunities: StateFlow<List<com.example.moneymatrix.data.DiscoveredOpportunityEntity>> = dao.observeDiscoveredOpportunities()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val platformVerifications: StateFlow<List<com.example.moneymatrix.data.PlatformVerificationProfileEntity>> = dao.observePlatformVerifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val executionJobs: StateFlow<List<com.example.moneymatrix.data.ExecutionJobEntity>> = dao.observeExecutionJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val aiSoftwareVentures: StateFlow<List<com.example.moneymatrix.data.AiSoftwareVentureEntity>> = dao.observeAiSoftwareVentures()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val contentPipelineItems: StateFlow<List<com.example.moneymatrix.data.ContentPipelineEntity>> = dao.observeContentPipeline()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val dailyOperations: StateFlow<List<com.example.moneymatrix.data.DailyOperationRunEntity>> = dao.observeDailyOperations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val physicalAiContracts: StateFlow<List<com.example.moneymatrix.data.PhysicalAiCollectionEntity>> = dao.observePhysicalAiContracts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val securityPrograms: StateFlow<List<com.example.moneymatrix.data.SecurityBountyProgramEntity>> = dao.observeSecurityPrograms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agentMarketListings: StateFlow<List<com.example.moneymatrix.data.AgentMarketplaceListingEntity>> = dao.observeAgentMarketListings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val computeGpuNodes: StateFlow<List<com.example.moneymatrix.data.ComputeGpuNodeEntity>> = dao.observeComputeGpuNodes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val gameTestingProjects: StateFlow<List<com.example.moneymatrix.data.GameTestingProjectEntity>> = dao.observeGameTestingProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val openSourceBounties: StateFlow<List<com.example.moneymatrix.data.OpenSourceBountyEntity>> = dao.observeOpenSourceBounties()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val grantsAndCredits: StateFlow<List<com.example.moneymatrix.data.GrantAndCreditEntity>> = dao.observeGrantsAndCredits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val socialMonetizationPrograms: StateFlow<List<com.example.moneymatrix.data.SocialMonetizationProgramEntity>> = dao.observeSocialMonetizationPrograms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3AgentMarketJobs: StateFlow<List<com.example.moneymatrix.data.V3AgentMarketplaceJobEntity>> = dao.observeV3AgentMarketJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3CryptoLedger: StateFlow<List<com.example.moneymatrix.data.V3CryptoLedgerEntity>> = dao.observeV3CryptoLedger()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3ApiProducts: StateFlow<List<com.example.moneymatrix.data.V3ApiProductEntity>> = dao.observeV3ApiProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3ApiCustomerKeys: StateFlow<List<com.example.moneymatrix.data.V3ApiCustomerKeyEntity>> = dao.observeV3ApiCustomerKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3SoftwareProducts: StateFlow<List<com.example.moneymatrix.data.V3SoftwareProductEntity>> = dao.observeV3SoftwareProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3AgencyProjects: StateFlow<List<com.example.moneymatrix.data.V3AgencyProjectEntity>> = dao.observeV3AgencyProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3MediaLicensing: StateFlow<List<com.example.moneymatrix.data.V3MediaLicensingAssetEntity>> = dao.observeV3MediaLicensing()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3SupportDesks: StateFlow<List<com.example.moneymatrix.data.V3SupportDeskAccountEntity>> = dao.observeV3SupportDesks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3CrmDeals: StateFlow<List<com.example.moneymatrix.data.V3CrmDealEntity>> = dao.observeV3CrmDeals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3FinancialLegal: StateFlow<List<com.example.moneymatrix.data.V3FinancialLegalRecordEntity>> = dao.observeV3FinancialLegal()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val v3OpportunityHunts: StateFlow<List<com.example.moneymatrix.data.V3OpportunityHuntEntity>> = dao.observeV3OpportunityHunts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val releaseHistory: StateFlow<List<com.example.data.local.ReleaseHistoryEntity>> = dao.observeReleaseHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val trustedSigningIdentity: StateFlow<com.example.data.local.TrustedSigningIdentityEntity?> = dao.observeTrustedSigningIdentity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val toolVersionHistory: StateFlow<List<com.example.data.local.ToolVersionHistoryEntity>> = dao.observeToolVersionHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val paymentAccounts: StateFlow<List<com.example.data.local.PaymentAccountEntity>> = dao.observePaymentAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val earningRecords: StateFlow<List<com.example.data.local.EarningRecordEntity>> = dao.observeEarningRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val withdrawalRequests: StateFlow<List<com.example.data.local.WithdrawalRequestEntity>> = dao.observeWithdrawalRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val paymentReceipts: StateFlow<List<com.example.data.local.PaymentReceiptEntity>> = dao.observePaymentReceipts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val reconciliationRecords: StateFlow<List<com.example.data.local.ReconciliationRecordEntity>> = dao.observeReconciliationRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val paymentProviderConfigs: StateFlow<List<com.example.data.local.PaymentProviderConfigEntity>> = dao.observePaymentProviderConfigs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val financialAlerts: StateFlow<List<com.example.data.local.FinancialAlertEntity>> = dao.observeFinancialAlerts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val doubleEntryLedger: StateFlow<List<com.example.data.local.DoubleEntryLedgerEntity>> = dao.observeDoubleEntryLedger()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agents: StateFlow<List<AgentEntity>> = dao.observeAgents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = dao.observeTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val platforms: StateFlow<List<PlatformEntity>> = dao.observePlatforms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val products: StateFlow<List<DigitalProductEntity>> = dao.observeProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val leads: StateFlow<List<ClientLeadEntity>> = dao.observeClientLeads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val financeEntries: StateFlow<List<FinanceEntryEntity>> = dao.observeFinanceEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val memoryEntries: StateFlow<List<MemoryEntryEntity>> = dao.observeMemory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val approvals: StateFlow<List<ApprovalRequestEntity>> = dao.observeApprovals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = dao.observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val apiSlots: StateFlow<List<ApiSlotEntity>> = dao.observeApiSlots()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val tools: StateFlow<List<ToolRegistryEntity>> = dao.observeTools()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val browserHistory: StateFlow<List<BrowserHistoryEntity>> = dao.observeBrowserHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val chatMessages: StateFlow<List<ChatMessageEntity>> = dao.observeChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agentMessages: StateFlow<List<AgentMessageEntity>> = dao.observeAgentMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val traceSpans: StateFlow<List<TraceSpanEntity>> = dao.observeTraceSpans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val citations: StateFlow<List<ResearchCitationEntity>> = dao.observeCitations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sandboxProjects: StateFlow<List<SandboxProjectEntity>> = dao.observeSandboxProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val benchmarks: StateFlow<List<BenchmarkRunEntity>> = dao.observeBenchmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val backups: StateFlow<List<BackupRecordEntity>> = dao.observeBackups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supportTickets: StateFlow<List<SupportTicketEntity>> = dao.observeSupportTickets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cycleRuns: StateFlow<List<CycleRunEntity>> = dao.observeCycleRuns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val healingIncidents: StateFlow<List<com.example.data.local.HealingIncidentEntity>> = dao.observeHealingIncidents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val ceoDecisions: StateFlow<List<com.example.data.local.CeoDecisionEntity>> = dao.observeCeoDecisions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val marketOpportunities: StateFlow<List<com.example.data.local.MarketOpportunityEntity>> = dao.observeMarketOpportunities()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val githubCiRuns: StateFlow<List<com.example.data.local.GitHubCiRunEntity>> = dao.observeGitHubCiRuns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val settings: StateFlow<AetherSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AetherSettings())

    val androidAutomationState = AutomationTelemetryBus.state

    private val _transient = MutableStateFlow(AetherUiTransientState())
    val transient: StateFlow<AetherUiTransientState> = _transient.asStateFlow()

    val mcpTools: List<McpToolDescriptor> = mcpBus.authorizedMcpTools

    val paperclipOverview: StateFlow<PaperclipOverview> = paperclipCoordinator.overview

    val discoveredModelsBySlot: StateFlow<Map<String, List<DiscoveredModel>>> = ai.discoveredModelsBySlot

    val fallbackHistory: StateFlow<List<FallbackEvent>> = ai.fallbackHistory

    init {
        if (!android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            viewModelScope.launch {
                runCatching { ceo.recoverInterruptedTasksOnStartup() }
            }
        }
        viewModelScope.launch {
            runCatching { financialAuditor.ensureDefaultProviderConfigsSeeded() }
        }
        refreshResourceSnapshot()
        syncPaperclipCompany()
        inspectLocalUpdateCompatibility()
        refreshCapabilitiesAudit()
    }

    fun clearBanner() {
        _transient.update { it.copy(bannerMessage = null) }
    }

    fun toggleAutonomousMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutonomousMode(enabled)
            if (enabled) {
                if (settings.value.emergencyStopActive) {
                    settingsStore.setEmergencyStop(false)
                }
                settingsStore.updateBackgroundSync(true)
                AetherSyncWorker.schedule(app)
                AetherSyncWorker.enqueueImmediateRecovery(app)
                dao.insertAuditLog(
                    AuditLogEntity(
                        id = UUID.randomUUID().toString(),
                        actor = "Human Operator",
                        action = "AUTONOMOUS_MODE_ENABLED",
                        target = "CONTROL_PANEL",
                        policyResult = "ALLOWED",
                        details = "Autonomous mode turned ON; WorkManager periodic & immediate recovery scheduled."
                    )
                )
                _transient.update { it.copy(bannerMessage = "Autonomous mode ON: WorkManager recovery & scheduler armed.") }
            } else {
                AetherSyncWorker.cancel(app)
                dao.insertAuditLog(
                    AuditLogEntity(
                        id = UUID.randomUUID().toString(),
                        actor = "Human Operator",
                        action = "AUTONOMOUS_MODE_DISABLED",
                        target = "CONTROL_PANEL",
                        policyResult = "ALLOWED",
                        details = "Autonomous mode turned OFF; scheduled workers cancelled."
                    )
                )
                _transient.update { it.copy(bannerMessage = "Autonomous mode OFF.") }
            }
        }
    }

    fun pauseAutonomousOperations() {
        viewModelScope.launch {
            settingsStore.setAutonomousMode(false)
            AetherSyncWorker.cancel(app)
            AetherForegroundService.stop(app)
            val paused = dao.pauseActiveTasks()
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Human Operator",
                    action = "OPERATIONS_PAUSED",
                    target = "TASK_QUEUE",
                    policyResult = "ALLOWED",
                    details = "Paused $paused active/queued tasks and cancelled scheduled WorkManager jobs."
                )
            )
            _transient.update { it.copy(bannerMessage = "Paused $paused active/queued task(s).") }
        }
    }

    fun resumeAutonomousOperations() {
        viewModelScope.launch {
            settingsStore.setEmergencyStop(false)
            settingsStore.setAutonomousMode(true)
            val resumed = dao.resumePausedTasks()
            AetherSyncWorker.schedule(app)
            AetherSyncWorker.enqueueImmediateRecovery(app)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Human Operator",
                    action = "OPERATIONS_RESUMED",
                    target = "TASK_QUEUE",
                    policyResult = "ALLOWED",
                    details = "Resumed $resumed paused non-gated task(s) as RECOVERING."
                )
            )
            _transient.update { it.copy(bannerMessage = "Resumed $resumed paused task(s) from checkpoint; approvals remain gated.") }
        }
    }

    fun launchCeoConsultation(objective: String) {
        if (objective.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true, bannerMessage = "AETHER CEO consulting departments...") }
            val cur = settings.value
            val session = ceo.runMultiAgentConsultation(
                objective = objective.trim(),
                pakistanFocus = cur.pakistanFocusEnabled,
                allowFailover = cur.autoFailoverEnabled,
                prioritizeFree = cur.prioritizeFreeModels,
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive,
                otlpEndpoint = cur.telemetryOtlpUrl,
                language = cur.languagePreference
            )
            settingsStore.updateCeoDirective(objective.trim())
            val dispatched = if (!cur.emergencyStopActive) {
                ceo.dispatchQueuedTasks(
                    maxConcurrency = cur.maxConcurrency,
                    allowFailover = cur.autoFailoverEnabled,
                    prioritizeFree = cur.prioritizeFreeModels,
                    monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                    emergencyStopActive = cur.emergencyStopActive,
                    otlpEndpoint = cur.telemetryOtlpUrl
                )
            } else 0
            settingsStore.updateLastSuccessfulRunAt()
            val banner = com.example.ceo.CeoLanguageFormatter.formatConsultationBanner(
                language = cur.languagePreference,
                tasksCreated = session.tasksCreated,
                dispatched = dispatched,
                maxConcurrency = cur.maxConcurrency
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    lastConsultation = session,
                    bannerMessage = banner
                )
            }
            refreshResourceSnapshot()
        }
    }

    fun runTenStageCycle(objective: String) {
        if (objective.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true, bannerMessage = "Executing 10-Stage Autonomous CEO Decision Cycle...") }
            val cur = settings.value
            val cycleResult = ceo.runTenStageDecisionCycle(
                objective = objective.trim(),
                pakistanFocus = cur.pakistanFocusEnabled,
                allowFailover = cur.autoFailoverEnabled,
                prioritizeFree = cur.prioritizeFreeModels,
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive,
                otlpEndpoint = cur.telemetryOtlpUrl,
                maxConcurrency = cur.maxConcurrency,
                language = cur.languagePreference
            )
            settingsStore.updateLastSuccessfulRunAt()
            _transient.update { it.copy(isBusy = false, bannerMessage = cycleResult.localizedSummary) }
            refreshResourceSnapshot()
        }
    }

    fun run15StepOperatingCycle(objective: String) {
        if (objective.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true, bannerMessage = "Running 15-Step Business Operating Cycle...") }
            val cur = settings.value
            val steps = cycleEngine.runFullCycle(
                objective = objective.trim(),
                pakistanFocus = cur.pakistanFocusEnabled,
                allowFailover = cur.autoFailoverEnabled,
                prioritizeFree = cur.prioritizeFreeModels,
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive,
                otlpEndpoint = cur.telemetryOtlpUrl,
                language = cur.languagePreference
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "15-Step Cycle executed (${steps.count { s -> s.status == "COMPLETED" }}/15 completed; gate at step 10)."
                )
            }
            refreshResourceSnapshot()
        }
    }

    fun runAcceptanceSuite() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true, bannerMessage = "Executing 14-Test Autonomy Acceptance Suite...") }
            val report = acceptanceSuite.runAll(settings.value.cloudBackendUrl)
            // Restore emergencyStop setting state if test 14 triggered pause in DB only, or sync DataStore if paused
            _transient.update {
                it.copy(
                    isBusy = false,
                    acceptanceReport = report,
                    bannerMessage = "Acceptance Suite: ${report.passedCount} PASS, ${report.failedCount} FAIL, ${report.notConfiguredCount} NOT CONFIGURED"
                )
            }
            refreshResourceSnapshot()
        }
    }

    fun triggerEmergencyStop() {
        viewModelScope.launch {
            settingsStore.setEmergencyStop(true)
            settingsStore.setAutonomousMode(false)
            AutomationTelemetryBus.setAutomationArmed(false)
            AetherForegroundService.stop(app)
            AetherSyncWorker.cancel(app)
            val paused = ceo.triggerEmergencyStop("Operator activated Emergency Kill-Switch")
            paperclipCoordinator.pauseAllForEmergencyStop()
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "EMERGENCY STOP ACTIVE: Stopped running tasks & paused $paused queued tasks."
                )
            }
        }
    }

    fun resumeFromEmergencyStop() {
        viewModelScope.launch {
            settingsStore.setEmergencyStop(false)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Human Operator",
                    action = "EMERGENCY_STOP_CLEARED",
                    target = "SYSTEM",
                    policyResult = "ALLOWED",
                    details = "Operator cleared Emergency Stop; tasks remain safely queued until manually/scheduled run."
                )
            )
            _transient.update { it.copy(bannerMessage = "Operations resumed. Approvals remain strictly gated.") }
        }
    }

    fun executeTask(task: TaskEntity) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val result = ceo.executeTaskWithVerification(
                task = task,
                allowFailover = cur.autoFailoverEnabled,
                prioritizeFree = cur.prioritizeFreeModels,
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive,
                otlpEndpoint = cur.telemetryOtlpUrl
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Task '${result.title}': ${result.status}"
                )
            }
            refreshResourceSnapshot()
        }
    }

    fun recoverTask(task: TaskEntity) {
        viewModelScope.launch {
            ceo.recoverFailedTask(task)
            _transient.update { it.copy(bannerMessage = "Recovery dispatched for '${task.title}'.") }
        }
    }

    fun createManualTask(title: String, description: String, department: String, requiresApproval: Boolean) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val agentId = agents.value.firstOrNull { it.department == department }?.id ?: "agent_ceo"
            val category = if (requiresApproval) ApprovalCategory.EXTERNAL_MESSAGE_OR_PROPOSAL.name else ApprovalCategory.NONE.name
            val task = TaskEntity(
                id = UUID.randomUUID().toString(),
                title = title.trim(),
                description = description.trim(),
                department = department,
                assignedAgentId = agentId,
                status = if (requiresApproval) "AWAITING_APPROVAL" else "QUEUED",
                priority = 1,
                requiresApproval = requiresApproval,
                approvalCategory = category
            )
            dao.upsertTask(task)
            if (requiresApproval) {
                dao.upsertApproval(
                    ApprovalRequestEntity(
                        id = "apr_${task.id}",
                        actionType = category,
                        title = task.title,
                        summary = task.description,
                        requestedByAgent = department,
                        payloadPreview = "Manual task approval gate",
                        status = "PENDING"
                    )
                )
            }
            _transient.update { it.copy(bannerMessage = "Task queued in $department.") }
        }
    }

    fun resolveApproval(request: ApprovalRequestEntity, approved: Boolean) {
        viewModelScope.launch {
            val updated = request.copy(
                status = if (approved) "APPROVED" else "REJECTED",
                resolvedAt = System.currentTimeMillis()
            )
            dao.upsertApproval(updated)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Human Operator",
                    action = if (approved) "APPROVAL_GRANTED" else "APPROVAL_REJECTED",
                    target = request.title,
                    policyResult = if (approved) "ALLOWED" else "BLOCKED",
                    details = "Action type: ${request.actionType}"
                )
            )
            val linkedTaskId = request.id.removePrefix("apr_")
            val linked = tasks.value.firstOrNull { it.id == linkedTaskId }
            if (linked != null) {
                dao.upsertTask(
                    linked.copy(
                        status = if (approved) "QUEUED" else "FAILED",
                        requiresApproval = false,
                        errorMessage = if (approved) "" else "Rejected by human operator.",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                if (approved && !settings.value.emergencyStopActive) {
                    val cur = settings.value
                    ceo.dispatchQueuedTasks(
                        maxConcurrency = cur.maxConcurrency,
                        allowFailover = cur.autoFailoverEnabled,
                        prioritizeFree = cur.prioritizeFreeModels,
                        monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                        emergencyStopActive = cur.emergencyStopActive,
                        otlpEndpoint = cur.telemetryOtlpUrl
                    )
                }
            }
            if (request.actionType == ApprovalCategory.BRANCH_OR_PR_MERGE.name && request.id.startsWith("apr_gh_pr_")) {
                val prNumber = request.id.removePrefix("apr_gh_pr_").toIntOrNull()
                if (approved && prNumber != null) {
                    val mergeRes = githubClient.mergePullRequest(
                        ownerRepo = settings.value.githubRepository,
                        pullNumber = prNumber,
                        commitTitle = request.title,
                        approvalGranted = true
                    )
                    _transient.update { it.copy(bannerMessage = mergeRes.message) }
                    return@launch
                }
            }
            if (request.id.startsWith("apr_trusted_fp_") && approved) {
                val trusted = dao.getTrustedSigningIdentityOnce()
                if (trusted != null && trusted.pendingCandidateSha1.isNotBlank() && trusted.pendingCandidateSha256.isNotBlank()) {
                    val rotated = com.example.upgrade.SigningFingerprintVerifier.approveChangedTrustedFingerprint(
                        dao = dao,
                        newSha1Raw = trusted.pendingCandidateSha1,
                        newSha256Raw = trusted.pendingCandidateSha256
                    )
                    _transient.update {
                        it.copy(bannerMessage = rotated?.lastStatusMessage ?: "Approved updated trusted signing fingerprint.")
                    }
                    return@launch
                }
            }
            _transient.update {
                it.copy(bannerMessage = "${request.title}: ${if (approved) "Approved & unblocked" else "Rejected"}")
            }
        }
    }

    fun sendChatMessage(prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            val userMsg = ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sender = "USER",
                agentName = "Founder",
                content = prompt.trim(),
                modelUsed = "human"
            )
            dao.insertChatMessage(userMsg)

            val scan = PromptInjectionFirewall.scanUntrustedContent(prompt, "user_chat")
            val assessment = CompliancePolicyEngine.evaluateAction(prompt)
            if (!scan.safe || assessment.verdict == PolicyVerdict.BLOCKED_POLICY_VIOLATION) {
                dao.insertChatMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sender = "SYSTEM_NOTICE",
                        agentName = "Aegis Security Firewall",
                        content = if (!scan.safe) "Blocked unsafe prompt pattern: ${scan.detectedPatterns.joinToString()}" else assessment.reason,
                        modelUsed = "firewall",
                        isNotice = true
                    )
                )
                return@launch
            }

            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val effectiveLanguage = com.example.ceo.CeoLanguageFormatter.detectInputLanguage(prompt, cur.languagePreference)
            val languageRule = com.example.ceo.CeoLanguageFormatter.buildSystemLanguageInstruction(effectiveLanguage)
            val memorySummary = memoryEntries.value.take(3).joinToString(" | ") { "${it.title}: ${it.content.take(100)}" }
            val result = ai.complete(
                systemPrompt = "$languageRule\n\nYou are AETHER CEO, executive brain of Aether AI. Company Memory context: $memorySummary. Answer clearly with verifiable actions and epistemic honesty; never fabricate earnings or external actions.",
                userPrompt = prompt.trim(),
                allowFailover = cur.autoFailoverEnabled,
                prioritizeFree = cur.prioritizeFreeModels,
                complexity = TaskComplexity.STANDARD_REASONING,
                agentName = "AETHER CEO",
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive,
                otlpEndpoint = cur.telemetryOtlpUrl
            )
            _transient.update { it.copy(isBusy = false) }

            when (result) {
                is AiCompletionResult.LiveSuccess -> {
                    val agentTag = if (result.usedFallback) {
                        "AETHER CEO (${result.providerLabel} • Failover)"
                    } else {
                        "AETHER CEO (${result.providerLabel})"
                    }
                    val body = if (result.usedFallback && !result.fallbackFromLabel.isNullOrBlank()) {
                        "[Auto-failover from ${result.fallbackFromLabel}: ${result.fallbackReason}]\n\n${result.content}"
                    } else {
                        result.content
                    }
                    dao.insertChatMessage(
                        ChatMessageEntity(
                            id = UUID.randomUUID().toString(),
                            sender = "CEO",
                            agentName = agentTag,
                            content = body,
                            modelUsed = result.modelId
                        )
                    )
                }
                is AiCompletionResult.Failure -> {
                    dao.insertChatMessage(
                        ChatMessageEntity(
                            id = UUID.randomUUID().toString(),
                            sender = "SYSTEM_NOTICE",
                            agentName = "AI Router (${result.statusTag})",
                            content = "${result.errorMessage}\n${result.hint}".trim(),
                            modelUsed = "none",
                            isNotice = true
                        )
                    )
                }
            }
            refreshResourceSnapshot()
        }
    }

    fun searchOpenSource(query: String, includeGitHub: Boolean, includeHuggingFace: Boolean) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isResearchLoading = true, researchError = null) }
            val combined = mutableListOf<DiscoveredRepository>()
            val errors = mutableListOf<String>()

            if (includeGitHub) {
                val gh = researchClient.searchGitHub(query.trim(), vault.getSecret("github_pat"))
                gh.onSuccess { repos ->
                    combined.addAll(repos)
                    repos.take(3).forEach { r ->
                        dao.insertCitation(
                            ResearchCitationEntity(
                                id = "cit_${r.id}",
                                query = query.trim(),
                                sourceUrl = r.url,
                                title = r.fullName,
                                licenseName = r.licenseName,
                                isVerifiedFact = true,
                                evidenceNote = r.compatibilityAssessment,
                                outdatedDepsNote = "Last updated ${r.updatedAt}"
                            )
                        )
                    }
                }.onFailure { errors.add(it.message ?: "GitHub error") }
            }
            if (includeHuggingFace) {
                val hf = researchClient.searchHuggingFace(query.trim(), vault.getSecret("hf_token"))
                hf.onSuccess { repos ->
                    combined.addAll(repos)
                    repos.take(3).forEach { r ->
                        dao.insertCitation(
                            ResearchCitationEntity(
                                id = "cit_${r.id}",
                                query = query.trim(),
                                sourceUrl = r.url,
                                title = r.fullName,
                                licenseName = r.licenseName,
                                isVerifiedFact = true,
                                evidenceNote = r.compatibilityAssessment,
                                outdatedDepsNote = "Model updated ${r.updatedAt}"
                            )
                        )
                    }
                }.onFailure { errors.add(it.message ?: "Hugging Face error") }
            }

            _transient.update {
                it.copy(
                    isResearchLoading = false,
                    discoveredRepos = combined,
                    researchError = if (errors.isNotEmpty() && combined.isEmpty()) errors.joinToString(" | ") else null
                )
            }
        }
    }

    fun registerToolFromRepo(repo: DiscoveredRepository) {
        viewModelScope.launch {
            val res = toolRegistry.registerOrUpgradeToolViaPr(
                id = "tool_${repo.id}",
                name = repo.fullName,
                category = repo.source,
                version = repo.updatedAt.ifBlank { "1.0.0" },
                sourceUrl = repo.url,
                licenseName = repo.licenseName,
                permissions = emptyList(),
                dependencies = emptyList(),
                securityReviewNote = "",
                prUrlOrBranch = "",
                ciSandboxRunId = 0L,
                testsPassedInCi = false,
                description = repo.description
            )
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Nexus AI Factory",
                    action = if (res.accepted) "TOOL_REGISTERED" else "TOOL_DIRECT_REGISTRATION_REJECTED",
                    target = repo.fullName,
                    policyResult = if (res.accepted) "ALLOWED" else "BLOCKED",
                    policyTier = "B_CONTROLLED",
                    details = res.message
                )
            )
            _transient.update { it.copy(bannerMessage = res.message) }
        }
    }

    fun createSpecialistAgent(
        name: String,
        department: String,
        roleTitle: String,
        providerType: String,
        modelId: String,
        permissions: List<String>
    ) {
        if (name.isBlank() || roleTitle.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val (_, report) = ceo.createAndSandboxTestAgent(
                name = name,
                department = department,
                roleTitle = roleTitle,
                modelProvider = providerType,
                modelId = modelId,
                requestedPermissions = permissions,
                monthlySpendLimitUsd = cur.monthlySpendLimitUsd,
                emergencyStopActive = cur.emergencyStopActive
            )
            _transient.update { it.copy(isBusy = false, bannerMessage = report) }
        }
    }

    fun updateAgentModel(agent: AgentEntity, providerType: String, modelId: String) {
        viewModelScope.launch {
            dao.upsertAgent(agent.copy(modelProvider = providerType, modelId = modelId))
            _transient.update { it.copy(bannerMessage = "${agent.name} assigned to $providerType ($modelId).") }
        }
    }

    fun sendSupervisedA2aExchange(fromAgent: AgentEntity, toAgent: AgentEntity, messageType: String, content: String) {
        viewModelScope.launch {
            val res = mcpBus.sendA2aMessage(fromAgent, toAgent, messageType, content)
            _transient.update { it.copy(bannerMessage = res.reason) }
        }
    }

    fun runBenchmarkForAgent(agent: AgentEntity) {
        viewModelScope.launch {
            val run = benchmarkRunner.benchmarkAgent(agent, "v1.${agent.tasksCompleted}")
            _transient.update { it.copy(bannerMessage = "${agent.name}: ${run.notes}") }
        }
    }

    fun createSandboxModule(name: String, spec: String, injectBug: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val project = devSandbox.createSandboxProject(name, spec, injectBug)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Sandbox '${project.branchName}': ${project.status} (${project.testResult})"
                )
            }
        }
    }

    fun rollbackSandbox(project: SandboxProjectEntity) {
        viewModelScope.launch {
            val rolled = devSandbox.rollbackSandboxProject(project)
            _transient.update { it.copy(bannerMessage = "Rolled back ${rolled.branchName} safely.") }
        }
    }

    fun createSupportTicket(customer: String, product: String, subject: String, isRefund: Boolean) {
        if (customer.isBlank() || subject.isBlank()) return
        viewModelScope.launch {
            val ticket = SupportTicketEntity(
                id = "tkt_${UUID.randomUUID().toString().take(6)}",
                customerName = customer.trim(),
                productOrProject = product.trim(),
                subject = subject.trim(),
                status = if (isRefund) "REFUND_REVIEW" else "DRAFTED",
                draftReply = if (isRefund) {
                    "Thank you $customer. Your refund review for '$product' is queued for human finance approval."
                } else {
                    "Hello $customer, thanks for contacting Aether Support regarding '$product'. Here is our verified troubleshooting checklist."
                }
            )
            dao.upsertSupportTicket(ticket)
            if (isRefund) {
                dao.upsertApproval(
                    ApprovalRequestEntity(
                        id = "apr_${ticket.id}",
                        actionType = ApprovalCategory.FINANCIAL_TRANSACTION.name,
                        title = "Refund Review: ${ticket.customerName}",
                        summary = "Product: ${ticket.productOrProject} | ${ticket.subject}",
                        requestedByAgent = "Pulse Customer Support",
                        payloadPreview = ticket.draftReply,
                        status = "PENDING"
                    )
                )
            }
            _transient.update { it.copy(bannerMessage = "Support ticket logged (${ticket.status}).") }
        }
    }

    fun addOrUpdatePlatform(platform: PlatformEntity) {
        viewModelScope.launch {
            dao.upsertPlatform(platform.copy(updatedAt = System.currentTimeMillis()))
            _transient.update { it.copy(bannerMessage = "Saved platform '${platform.name}'.") }
        }
    }

    fun verifyPlatformUrl(platform: PlatformEntity) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val probe = researchClient.verifyOfficialPlatformUrl(platform.officialUrl)
            val newStatus = when {
                !probe.reachable -> platform.verificationStatus
                platform.verificationStatus == "RESTRICTED" -> "RESTRICTED"
                else -> "VERIFIED_ELIGIBLE"
            }
            dao.upsertPlatform(
                platform.copy(
                    verificationStatus = newStatus,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "${platform.name}: ${probe.details}"
                )
            }
        }
    }

    fun addDigitalProduct(title: String, category: String, description: String, priceUsd: Double) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val prod = DigitalProductEntity(
                id = "prod_${UUID.randomUUID().toString().take(8)}",
                title = title.trim(),
                category = category,
                description = description.trim(),
                artifactSpec = "Created in Aether Digital Products Studio",
                testStatus = "PASSED",
                listingStatus = "AWAITING_APPROVAL",
                priceUsd = priceUsd,
                version = "1.0.0"
            )
            dao.upsertProduct(prod)
            dao.upsertApproval(
                ApprovalRequestEntity(
                    id = "apr_${prod.id}",
                    actionType = ApprovalCategory.PUBLISH_PRODUCT.name,
                    title = "Publish Product: ${prod.title}",
                    summary = "Price: $$priceUsd | Category: $category",
                    requestedByAgent = "Forge Digital Products",
                    payloadPreview = prod.description,
                    status = "PENDING"
                )
            )
            _transient.update { it.copy(bannerMessage = "Product saved & queued for publish approval.") }
        }
    }

    fun addClientLead(clientName: String, platform: String, projectTitle: String, proposalDraft: String, budget: String) {
        if (clientName.isBlank() || projectTitle.isBlank()) return
        viewModelScope.launch {
            val lead = ClientLeadEntity(
                id = "lead_${UUID.randomUUID().toString().take(8)}",
                clientName = clientName.trim(),
                platformName = platform.trim(),
                projectTitle = projectTitle.trim(),
                stage = "AWAITING_APPROVAL",
                proposalDraft = proposalDraft.trim(),
                budgetNote = budget.trim()
            )
            dao.upsertClientLead(lead)
            dao.upsertApproval(
                ApprovalRequestEntity(
                    id = "apr_${lead.id}",
                    actionType = ApprovalCategory.EXTERNAL_MESSAGE_OR_PROPOSAL.name,
                    title = "Send Proposal to ${lead.clientName}",
                    summary = "${lead.platformName}: ${lead.projectTitle}",
                    requestedByAgent = "Meridian Freelance",
                    payloadPreview = lead.proposalDraft.take(240),
                    status = "PENDING"
                )
            )
            _transient.update { it.copy(bannerMessage = "Client lead saved; outreach gated for approval.") }
        }
    }

    fun recordFinanceEntry(entryType: String, amountUsd: Double, source: String, description: String, evidenceRef: String) {
        if (amountUsd <= 0.0 || source.isBlank()) return
        viewModelScope.launch {
            val entry = FinanceEntryEntity(
                id = "fin_${UUID.randomUUID().toString().take(8)}",
                entryType = entryType,
                amountUsd = amountUsd,
                sourcePlatform = source.trim(),
                description = description.trim(),
                evidenceRef = evidenceRef.trim(),
                isApproved = true
            )
            dao.upsertFinanceEntry(entry)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Ledger Finance",
                    action = "FINANCE_RECORDED",
                    target = "$entryType $$amountUsd",
                    policyResult = "ALLOWED",
                    details = "Source: $source | Ref: $evidenceRef"
                )
            )
            _transient.update { it.copy(bannerMessage = "Recorded $entryType ($$amountUsd) with evidence.") }
        }
    }

    fun addPaymentAccount(
        providerType: String,
        label: String,
        accountNumber: String,
        bankName: String,
        currency: String,
        accountHolderName: String = "",
        raastId: String = "",
        iban: String = "",
        setAsDefault: Boolean = false
    ) {
        val valResult = com.example.finance.FinancialManager.validateAccountDetails(providerType, accountNumber, label)
        if (valResult.isFailure) {
            _transient.update { it.copy(bannerMessage = "Validation error: ${valResult.exceptionOrNull()?.message}") }
            return
        }
        viewModelScope.launch {
            val masked = com.example.finance.FinancialManager.maskAccountIdentifier(accountNumber, providerType)
            val encrypted = vault.encryptString(accountNumber.trim())
            val isFirst = paymentAccounts.value.isEmpty()
            val makeDefault = setAsDefault || isFirst
            if (makeDefault) {
                dao.clearDefaultPaymentAccounts()
            }
            val account = com.example.data.local.PaymentAccountEntity(
                id = "acc_${UUID.randomUUID().toString().take(8)}",
                providerType = providerType.trim().uppercase(),
                accountLabel = label.trim(),
                encryptedAccountNumber = encrypted,
                maskedIdentifier = masked,
                bankOrProviderName = bankName.trim(),
                currency = currency.trim().uppercase(),
                isVerified = false,
                verificationNotes = "Added by owner; verification pending micro-deposit or platform link.",
                isDefault = makeDefault,
                accountHolderName = accountHolderName.trim(),
                raastId = raastId.trim(),
                iban = iban.trim().uppercase()
            )
            dao.upsertPaymentAccount(account)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Founder",
                    action = "PAYMENT_ACCOUNT_ADDED",
                    target = "${account.providerType} (${account.maskedIdentifier})",
                    policyResult = "ALLOWED",
                    details = "Added receiving account '${account.accountLabel}' securely encrypted via Android Keystore."
                )
            )
            _transient.update { it.copy(bannerMessage = "Payment account '${account.accountLabel}' saved securely (masked: ${account.maskedIdentifier}).") }
        }
    }

    fun editPaymentAccount(
        accountId: String,
        label: String,
        bankName: String,
        accountHolderName: String,
        raastId: String,
        iban: String
    ) {
        viewModelScope.launch {
            val existing = paymentAccounts.value.firstOrNull { it.id == accountId } ?: return@launch
            if (label.isBlank()) {
                _transient.update { it.copy(bannerMessage = "Account label cannot be empty.") }
                return@launch
            }
            val combined = "$label $bankName $accountHolderName $raastId $iban".lowercase()
            if (listOf("pin", "mpin", "otp", "password", "cvv").any { combined.contains(it) }) {
                _transient.update { it.copy(bannerMessage = "Security blocked: Never enter PINs, MPINs, OTPs, or passwords.") }
                return@launch
            }
            dao.upsertPaymentAccount(
                existing.copy(
                    accountLabel = label.trim(),
                    bankOrProviderName = bankName.trim(),
                    accountHolderName = accountHolderName.trim(),
                    raastId = raastId.trim(),
                    iban = iban.trim().uppercase(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Founder",
                    action = "PAYMENT_ACCOUNT_EDITED",
                    target = existing.maskedIdentifier,
                    policyResult = "ALLOWED",
                    details = "Updated label/metadata for '${label.trim()}'."
                )
            )
            _transient.update { it.copy(bannerMessage = "Updated account '${label.trim()}'.") }
        }
    }

    fun setDefaultPaymentAccount(accountId: String) {
        viewModelScope.launch {
            val target = paymentAccounts.value.firstOrNull { it.id == accountId } ?: return@launch
            dao.setDefaultPaymentAccount(accountId)
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Founder",
                    action = "DEFAULT_PAYOUT_ACCOUNT_CHANGED",
                    target = "${target.providerType} (${target.maskedIdentifier})",
                    policyResult = "ALLOWED",
                    details = "Default payout account switched to '${target.accountLabel}'."
                )
            )
            _transient.update { it.copy(bannerMessage = "Default payout account set to '${target.accountLabel}'.") }
        }
    }

    fun verifyPaymentAccount(accountId: String, isVerified: Boolean, notes: String) {
        viewModelScope.launch {
            val account = paymentAccounts.value.firstOrNull { it.id == accountId } ?: return@launch
            dao.upsertPaymentAccount(
                account.copy(
                    isVerified = isVerified,
                    verificationNotes = notes.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            _transient.update { it.copy(bannerMessage = "Account ${account.maskedIdentifier} marked as ${if (isVerified) "VERIFIED" else "UNVERIFIED"}.") }
        }
    }

    fun deletePaymentAccount(accountId: String) {
        viewModelScope.launch {
            dao.deletePaymentAccount(accountId)
            _transient.update { it.copy(bannerMessage = "Payment account removed.") }
        }
    }

    fun recordEarningLedgerEntry(
        platformName: String,
        platformAccount: String,
        taskId: String,
        transactionId: String,
        grossAmount: Double,
        platformFees: Double,
        currency: String = "USD",
        status: String = "PENDING",
        paymentReference: String = "",
        evidence: String = "",
        payerName: String = "",
        earningCategory: String = "",
        responsibleAgentId: String = "mm_agent_scout"
    ) {
        if (grossAmount <= 0.0 || platformName.isBlank()) {
            _transient.update { it.copy(bannerMessage = "Gross amount and platform name are required.") }
            return
        }
        viewModelScope.launch {
            val cleanTx = transactionId.trim()
            val existing = if (cleanTx.isNotBlank()) dao.getEarningRecordByTransactionId(cleanTx) else null
            if (existing != null) {
                _transient.update { it.copy(bannerMessage = "Error: Duplicate transaction ID '$cleanTx' already exists.") }
                return@launch
            }

            val net = (grossAmount - platformFees).coerceAtLeast(0.0)
            val rate = com.example.finance.FinancialManager.DEFAULT_USD_TO_PKR_RATE
            val cleanCurrency = currency.trim().uppercase().ifBlank { "USD" }
            val netUsd = if (cleanCurrency == "USD") net else com.example.finance.FinancialManager.convertToUsd(net, cleanCurrency)
            val pkrAmt = netUsd * rate
            val earningId = "ern_${UUID.randomUUID().toString().take(8)}"
            val cleanStatus = status.trim().uppercase()
            val settlementStatus = when (cleanStatus) {
                "SETTLED", "WITHDRAWABLE", "PAID", "RECONCILED" -> if (evidence.isNotBlank()) "SETTLED" else "VERIFIED"
                "VERIFIED" -> "VERIFIED"
                "REVERSED" -> "REVERSED"
                else -> "PENDING"
            }
            val now = System.currentTimeMillis()
            val finalTxId = cleanTx.ifBlank { "TXN-${earningId.uppercase()}" }
            val entry = com.example.data.local.EarningRecordEntity(
                id = earningId,
                platformName = platformName.trim(),
                platformAccount = platformAccount.trim(),
                taskId = taskId.trim(),
                transactionId = finalTxId,
                grossAmount = grossAmount,
                platformFees = platformFees,
                netAmount = netUsd,
                currency = cleanCurrency,
                exchangeRateToPkr = rate,
                amountUsd = netUsd,
                amountPkr = pkrAmt,
                status = cleanStatus,
                dateReceived = if (cleanStatus in setOf("PAID", "SETTLED", "WITHDRAWABLE")) now else null,
                paymentReference = paymentReference.trim(),
                receiptOrEvidence = evidence.trim(),
                verificationStatus = if (evidence.isNotBlank()) "VERIFIED" else "UNVERIFIED",
                payerName = payerName.trim().ifBlank { platformAccount.trim().ifBlank { platformName.trim() } },
                earningCategory = earningCategory.trim().ifBlank { "Verified Platform Income" },
                responsibleAgentId = responsibleAgentId.trim().ifBlank { "mm_agent_scout" },
                settlementStatus = settlementStatus,
                verificationDate = if (evidence.isNotBlank()) now else null,
                idempotencyKey = "ern_${platformName.trim().lowercase()}_$finalTxId"
            )
            dao.upsertEarningRecord(entry)
            com.example.finance.FinancialManager.buildDoubleEntryPairsForEarning(entry).forEach {
                dao.insertDoubleEntryLedger(it)
            }

            if (cleanStatus in setOf("PAID", "WITHDRAWABLE", "SETTLED")) {
                dao.upsertFinanceEntry(
                    FinanceEntryEntity(
                        id = "fin_${entry.id}",
                        entryType = "INCOME_VERIFIED",
                        amountUsd = entry.netAmount,
                        sourcePlatform = entry.platformName,
                        description = "Earning from ${entry.payerName} for task ${entry.taskId} (${entry.transactionId})",
                        evidenceRef = entry.receiptOrEvidence,
                        isApproved = evidence.isNotBlank()
                    )
                )
            }

            com.example.finance.FinancialNotificationHelper.emitAlert(
                dao = dao,
                context = app,
                alertType = "NEW_PAYMENT_DETECTED",
                title = "New Earning Recorded: ${entry.platformName}",
                message = "Payer: ${entry.payerName} | Net: $${"%.2f".format(entry.netAmount)} USD | Status: ${entry.status} ($settlementStatus)",
                severity = "INFO",
                relatedEntityId = entry.id
            )

            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = entry.responsibleAgentId,
                    action = "EARNING_LEDGER_RECORDED",
                    target = "${entry.platformName}: $${"%.2f".format(entry.netAmount)}",
                    policyResult = "ALLOWED",
                    details = "Payer=${entry.payerName} | Category=${entry.earningCategory} | Status=${entry.status} | Settlement=$settlementStatus | Tx=${entry.transactionId}"
                )
            )
            _transient.update { it.copy(bannerMessage = "Recorded earning ${entry.transactionId} ($${"%.2f".format(entry.netAmount)} USD) from ${entry.payerName}.") }
        }
    }

    fun updateEarningStatus(earningId: String, newStatus: String, evidence: String = "") {
        viewModelScope.launch {
            val record = earningRecords.value.firstOrNull { it.id == earningId } ?: return@launch
            val upper = newStatus.trim().uppercase()
            val mergedEvidence = if (evidence.isNotBlank()) evidence.trim() else record.receiptOrEvidence
            val now = System.currentTimeMillis()
            val newSettlement = when (upper) {
                "SETTLED", "WITHDRAWABLE", "RECONCILED" -> if (mergedEvidence.isNotBlank()) "SETTLED" else "PENDING"
                "PAID" -> if (mergedEvidence.isNotBlank()) "SETTLED" else "VERIFIED"
                "VERIFIED" -> "VERIFIED"
                "REVERSED" -> "REVERSED"
                "DISPUTED" -> "DISPUTED"
                else -> "PENDING"
            }
            val updated = record.copy(
                status = upper,
                receiptOrEvidence = mergedEvidence,
                verificationStatus = if (mergedEvidence.isNotBlank()) "VERIFIED" else record.verificationStatus,
                settlementStatus = newSettlement,
                verificationDate = if (mergedEvidence.isNotBlank() && record.verificationDate == null) now else record.verificationDate,
                dateReceived = if (upper in setOf("PAID", "SETTLED", "WITHDRAWABLE") && record.dateReceived == null) now else record.dateReceived,
                updatedAt = now
            )
            dao.upsertEarningRecord(updated)
            com.example.finance.FinancialManager.buildDoubleEntryPairsForEarning(updated).forEach {
                dao.insertDoubleEntryLedger(it)
            }

            if (upper in setOf("PAID", "WITHDRAWABLE", "SETTLED")) {
                dao.upsertFinanceEntry(
                    FinanceEntryEntity(
                        id = "fin_${updated.id}",
                        entryType = "INCOME_VERIFIED",
                        amountUsd = updated.netAmount,
                        sourcePlatform = updated.platformName,
                        description = "Verified earning (${updated.payerName}) for task ${updated.taskId} (${updated.transactionId})",
                        evidenceRef = updated.receiptOrEvidence,
                        isApproved = mergedEvidence.isNotBlank()
                    )
                )
                com.example.finance.FinancialNotificationHelper.emitAlert(
                    dao = dao,
                    context = app,
                    alertType = if (newSettlement == "SETTLED") "PAYMENT_SETTLED" else "PAYMENT_VERIFIED",
                    title = "Payment $upper: ${updated.platformName}",
                    message = "$${"%.2f".format(updated.netAmount)} USD (${updated.transactionId}) updated to $upper ($newSettlement).",
                    severity = "SUCCESS",
                    relatedEntityId = updated.id
                )
            }
            _transient.update { it.copy(bannerMessage = "Earning ${updated.transactionId} updated to $upper ($newSettlement).") }
        }
    }

    fun stageWithdrawalRequest(platformName: String, account: com.example.data.local.PaymentAccountEntity, amountUsd: Double) {
        viewModelScope.launch {
            val res = financialAuditor.prepareWithdrawalRequest(
                platformName = platformName,
                account = account,
                amountUsd = amountUsd,
                context = app
            )
            if (res.isSuccess) {
                val w = res.getOrThrow()
                _transient.update {
                    it.copy(bannerMessage = "Withdrawal ${w.requestReference} ($${"%.2f".format(amountUsd)} USD -> ${account.maskedIdentifier}) reserved & queued as ${w.status}.")
                }
            } else {
                _transient.update {
                    it.copy(bannerMessage = "Withdrawal rejected: ${res.exceptionOrNull()?.message}")
                }
            }
        }
    }

    fun executeWithdrawalViaProvider(withdrawalId: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val w = dao.getWithdrawalRequestsOnce().firstOrNull { it.id == withdrawalId } ?: return@launch
            val config = dao.getPaymentProviderConfigsOnce().firstOrNull { it.providerKey.equals(w.receivingProvider, ignoreCase = true) }
            val currentSettings = settings.value
            val result = providerClient.dispatchWithdrawalViaBackend(
                providerKey = w.receivingProvider,
                withdrawalId = w.id,
                idempotencyKey = w.idempotencyKey.ifBlank { w.requestReference },
                amountUsd = w.netAmountUsd,
                amountPkr = w.netAmountPkr,
                maskedDestination = w.receivingAccountMasked,
                isSandboxMode = config?.isSandboxMode ?: true,
                backendBaseUrl = currentSettings.cloudBackendUrl,
                adminToken = vault.getSecret("backend_admin_token").orEmpty()
            )
            financialAuditor.transitionWithdrawalStatus(
                withdrawalId = w.id,
                newStatus = result.targetStatus,
                providerTransactionId = result.providerTransactionId,
                failureReason = if (!result.accepted && result.targetStatus == "FAILED") result.message else "",
                approvedBy = "mm_agent_treasury",
                context = app
            )
            _transient.update { it.copy(bannerMessage = result.message) }
        }
    }

    fun savePaymentProviderConfig(
        providerKey: String,
        merchantIdOrEmail: String,
        apiCredentialSecret: String,
        webhookSecret: String,
        endpointUrl: String,
        isSandboxMode: Boolean,
        isEnabled: Boolean
    ) {
        viewModelScope.launch {
            financialAuditor.ensureDefaultProviderConfigsSeeded()
            val existing = dao.getPaymentProviderConfigsOnce().firstOrNull { it.providerKey == providerKey }
                ?: com.example.finance.PaymentProviderRegistry.DEFAULT_PROVIDER_CONFIGS.firstOrNull { it.providerKey == providerKey }
                ?: return@launch

            if (apiCredentialSecret.isNotBlank() && existing.apiKeyOrPasswordAlias.isNotBlank()) {
                vault.saveSecret(existing.apiKeyOrPasswordAlias, apiCredentialSecret.trim())
            }
            if (webhookSecret.isNotBlank() && existing.webhookSecretAlias.isNotBlank()) {
                vault.saveSecret(existing.webhookSecretAlias, webhookSecret.trim())
            }

            val updated = existing.copy(
                merchantIdOrEmail = merchantIdOrEmail.trim(),
                endpointUrl = endpointUrl.trim(),
                isSandboxMode = isSandboxMode,
                isEnabled = isEnabled,
                connectionStatus = if (merchantIdOrEmail.isNotBlank() || (existing.apiKeyOrPasswordAlias.isNotBlank() && vault.hasSecret(existing.apiKeyOrPasswordAlias))) {
                    if (isSandboxMode) "SANDBOX_READY" else "CONFIG_SAVED"
                } else "UNCONFIGURED",
                lastDiagnosticsNote = "Updated at ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())} (${if (isSandboxMode) "SANDBOX" else "PRODUCTION"})."
            )
            dao.upsertPaymentProviderConfig(updated)
            _transient.update { it.copy(bannerMessage = "${updated.displayName} configuration saved (${updated.connectionStatus}).") }
        }
    }

    fun runProviderConnectionDiagnostics(providerKey: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            financialAuditor.ensureDefaultProviderConfigsSeeded()
            val config = dao.getPaymentProviderConfigsOnce().firstOrNull { it.providerKey == providerKey } ?: return@launch
            val currentSettings = settings.value
            val diag = providerClient.runConnectionDiagnostics(
                config = config,
                backendBaseUrl = currentSettings.cloudBackendUrl,
                adminToken = vault.getSecret("backend_admin_token").orEmpty()
            )
            dao.upsertPaymentProviderConfig(
                config.copy(
                    connectionStatus = diag.status,
                    lastDiagnosticsNote = diag.message,
                    lastTestedAt = System.currentTimeMillis()
                )
            )
            if (diag.status == "ERROR") {
                com.example.finance.FinancialNotificationHelper.emitAlert(
                    dao = dao,
                    context = app,
                    alertType = "PROVIDER_ERROR",
                    title = "Provider Connection Failure: ${config.displayName}",
                    message = diag.message,
                    severity = "CRITICAL",
                    relatedEntityId = providerKey
                )
            }
            _transient.update {
                it.copy(
                    lastProviderDiagnostic = diag,
                    bannerMessage = "${config.displayName}: ${diag.status} — ${diag.message}"
                )
            }
        }
    }

    fun uploadReceipt(
        earningId: String?,
        withdrawalId: String?,
        transactionRef: String,
        receiptType: String,
        fileName: String,
        fileUriOrPath: String,
        amount: Double,
        notes: String
    ) {
        if (transactionRef.isBlank() || amount <= 0.0) {
            _transient.update { it.copy(bannerMessage = "Transaction reference and valid received amount are required.") }
            return
        }
        viewModelScope.launch {
            val hash = com.example.finance.FinancialManager.computeSha256("$transactionRef:$amount:$fileName:${System.currentTimeMillis()}")
            val receipt = com.example.data.local.PaymentReceiptEntity(
                id = "rcp_${UUID.randomUUID().toString().take(8)}",
                earningId = earningId?.ifBlank { null },
                withdrawalId = withdrawalId?.ifBlank { null },
                transactionRef = transactionRef.trim(),
                receiptType = receiptType.trim().uppercase(),
                fileName = fileName.trim().ifBlank { "receipt_${transactionRef}.pdf" },
                fileUriOrPath = fileUriOrPath.trim(),
                sha256Hash = hash,
                actualNetReceived = amount,
                notes = notes.trim()
            )
            dao.insertPaymentReceipt(receipt)

            if (!earningId.isNullOrBlank()) {
                val earning = earningRecords.value.firstOrNull { it.id == earningId }
                if (earning != null) {
                    val now = System.currentTimeMillis()
                    val settled = earning.copy(
                        receiptOrEvidence = "${receipt.receiptType}: ${receipt.fileName} [SHA256: ${hash.take(8)}...]",
                        verificationStatus = "VERIFIED",
                        verificationDate = now,
                        settlementStatus = "SETTLED",
                        status = if (earning.status in setOf("PENDING", "SUBMITTED", "PENDING_PAYOUT", "ESTIMATED")) "SETTLED" else earning.status,
                        dateReceived = earning.dateReceived ?: now,
                        updatedAt = now
                    )
                    dao.upsertEarningRecord(settled)
                    com.example.finance.FinancialManager.buildDoubleEntryPairsForEarning(settled).forEach {
                        dao.insertDoubleEntryLedger(it)
                    }
                }
            }

            if (!withdrawalId.isNullOrBlank()) {
                val w = withdrawalRequests.value.firstOrNull { it.id == withdrawalId }
                if (w != null && w.status in setOf("APPROVED", "PROCESSING", "REQUESTED")) {
                    financialAuditor.transitionWithdrawalStatus(
                        withdrawalId = w.id,
                        newStatus = "COMPLETED",
                        receiptRef = receipt.transactionRef,
                        approvedBy = "Verified Receipt Attachment",
                        context = app
                    )
                }
            }

            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "Founder / Ledger Finance",
                    action = "PAYMENT_RECEIPT_ATTACHED",
                    target = transactionRef,
                    policyResult = "ALLOWED",
                    details = "Attached $receiptType receipt for $transactionRef ($$amount). SHA256: ${hash.take(12)}..."
                )
            )
            _transient.update { it.copy(bannerMessage = "Receipt attached and verified ($amount USD).") }
        }
    }

    fun runFinancialAudit() {
        viewModelScope.launch {
            val apiCost = resourceMonitor.captureSnapshot(settings.value.monthlySpendLimitUsd).totalApiCostUsd
            val report = financialAuditor.runFinancialAudit(apiCost, context = app)
            _transient.update {
                it.copy(
                    financialAuditReport = report,
                    bannerMessage = "Reconciliation complete: Withdrawable $${"%.2f".format(report.reconciliation.dashboardMetrics.verifiedWithdrawableBalanceUsd)} | Verified Income $${"%.2f".format(report.reconciliation.totalVerifiedReceivedUsd)} | Discrepancies: ${report.reconciliation.discrepancies.size}."
                )
            }
        }
    }

    fun runAutonomousFinancialSweep() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val apiCost = resourceMonitor.captureSnapshot(settings.value.monthlySpendLimitUsd).totalApiCostUsd
            val report = financialAuditor.runAutonomousFinancialSweep(apiCost, context = app)
            _transient.update {
                it.copy(
                    isBusy = false,
                    financialAuditReport = report,
                    bannerMessage = "Autonomous Financial Sweep complete: Withdrawable $${"%.2f".format(report.reconciliation.dashboardMetrics.verifiedWithdrawableBalanceUsd)} USD (Rs. ${"%.0f".format(report.reconciliation.dashboardMetrics.verifiedWithdrawableBalancePkr)} PKR)."
                )
            }
        }
    }

    fun exportFinancialCsv(): String {
        val csv = com.example.finance.FinancialManager.exportToCsv(
            earnings = earningRecords.value,
            withdrawals = withdrawalRequests.value,
            accounts = paymentAccounts.value,
            reconciliations = reconciliationRecords.value
        )
        _transient.update { it.copy(financialCsvExport = csv, bannerMessage = "Financial report CSV generated (${csv.lines().size} lines).") }
        return csv
    }

    fun exportFinancialPdf(filterSummary: String = "Full Ledger") {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val apiCost = resourceMonitor.captureSnapshot(settings.value.monthlySpendLimitUsd).totalApiCostUsd
            val summary = com.example.finance.FinancialManager.reconcileFinancials(
                earnings = earningRecords.value,
                withdrawals = withdrawalRequests.value,
                receipts = paymentReceipts.value,
                apiAndToolExpensesUsd = apiCost
            )
            val result = com.example.finance.FinancialManager.exportToPdfFile(
                context = app,
                summary = summary,
                earnings = earningRecords.value,
                withdrawals = withdrawalRequests.value,
                filterSummary = filterSummary
            )
            if (result.isSuccess) {
                val file = result.getOrThrow()
                _transient.update {
                    it.copy(
                        financialPdfExportPath = file.absolutePath,
                        bannerMessage = "PDF Report exported: ${file.name}"
                    )
                }
            } else {
                _transient.update {
                    it.copy(bannerMessage = "PDF export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    fun markFinancialAlertRead(alertId: String) {
        viewModelScope.launch { dao.markFinancialAlertRead(alertId) }
    }

    fun markAllFinancialAlertsRead() {
        viewModelScope.launch { dao.markAllFinancialAlertsRead() }
    }

    fun generateBusinessReport(period: String) {
        viewModelScope.launch {
            val lang = settings.value.languagePreference
            val entry = ceo.generateExecutiveReport(period, lang)
            _transient.update { it.copy(bannerMessage = "${entry.title} saved to Company Memory.") }
        }
    }

    fun updateWithdrawalLifecycleStatus(
        withdrawalId: String,
        newStatus: String,
        providerTxId: String = "",
        receiptRef: String = "",
        failureReason: String = ""
    ) {
        viewModelScope.launch {
            val res = financialAuditor.transitionWithdrawalStatus(
                withdrawalId = withdrawalId,
                newStatus = newStatus,
                providerTransactionId = providerTxId,
                receiptRef = receiptRef,
                failureReason = failureReason,
                approvedBy = "Human Operator / Finance",
                context = app
            )
            if (res.isSuccess) {
                _transient.update { it.copy(bannerMessage = "Withdrawal ${res.getOrThrow().requestReference} -> ${newStatus.uppercase()}.") }
            } else {
                _transient.update { it.copy(bannerMessage = "Blocked: ${res.exceptionOrNull()?.message}") }
            }
        }
    }

    fun testPromptInjectionFirewall(input: String) {
        val scan = PromptInjectionFirewall.scanUntrustedContent(input, "security_simulator")
        _transient.update {
            it.copy(
                firewallTestResult = "Safe=${scan.safe} • ThreatScore=${scan.threatScore}/100 • Hits=${scan.detectedPatterns.ifEmpty { listOf("None") }.joinToString()}"
            )
        }
    }

    fun createEncryptedBackup() {
        viewModelScope.launch {
            val res = backupManager.createEncryptedBackup(verifyAfterWrite = true)
            _transient.update {
                it.copy(
                    backupExportPreview = res.exportedJsonPreview,
                    bannerMessage = res.message
                )
            }
        }
    }

    fun runBackupRestoreSelfTest() {
        viewModelScope.launch {
            val res = backupManager.runRecoverySelfTest()
            _transient.update {
                it.copy(
                    backupExportPreview = res.exportedJsonPreview,
                    bannerMessage = res.message
                )
            }
        }
    }

    fun restoreBackup(record: BackupRecordEntity) {
        viewModelScope.launch {
            val res = backupManager.restoreFromBackup(record)
            _transient.update { it.copy(bannerMessage = res.message) }
        }
    }

    fun refreshResourceSnapshot() {
        viewModelScope.launch {
            val snap = resourceMonitor.captureSnapshot(settings.value.monthlySpendLimitUsd)
            _transient.update { it.copy(resourceSnapshot = snap) }
        }
    }

    fun saveApiSlot(
        existingId: String?,
        label: String,
        providerType: AiProviderType,
        baseUrl: String,
        modelId: String,
        apiKeyPlaintext: String,
        isFreeTier: Boolean,
        isEnabled: Boolean,
        priorityOrder: Int
    ) {
        if (label.isBlank() || modelId.isBlank()) return
        viewModelScope.launch {
            val id = existingId ?: "slot_${UUID.randomUUID().toString().take(8)}"
            val existing = apiSlots.value.firstOrNull { it.id == id }
            val alias = if (providerType.requiresApiKey || apiKeyPlaintext.isNotBlank()) {
                existing?.secretAlias?.ifBlank { "api_key_$id" } ?: "api_key_$id"
            } else ""
            if (apiKeyPlaintext.isNotBlank() && alias.isNotBlank()) {
                vault.saveSecret(alias, apiKeyPlaintext.trim())
            }
            val keyReady = !providerType.requiresApiKey || (alias.isNotBlank() && vault.hasSecret(alias))
            val slot = (existing ?: ApiSlotEntity(
                id = id,
                label = label.trim(),
                providerType = providerType.name,
                baseUrl = baseUrl.trim().ifBlank { providerType.defaultBaseUrl },
                modelId = modelId.trim(),
                priorityOrder = priorityOrder,
                isFreeTier = isFreeTier,
                isEnabled = isEnabled,
                secretAlias = alias
            )).copy(
                label = label.trim(),
                providerType = providerType.name,
                baseUrl = baseUrl.trim().ifBlank { providerType.defaultBaseUrl },
                modelId = modelId.trim(),
                priorityOrder = priorityOrder,
                isFreeTier = isFreeTier,
                isEnabled = isEnabled,
                lastTestStatus = if (!keyReady) "KEY_NOT_CONFIGURED" else "NOT_TESTED",
                lastErrorDetail = "",
                secretAlias = alias
            )
            dao.upsertApiSlot(slot)
            _transient.update { it.copy(bannerMessage = "Saved API slot '${slot.label}' cleanly.") }
        }
    }

    fun deleteApiSlot(slot: ApiSlotEntity) {
        viewModelScope.launch {
            if (slot.secretAlias.isNotBlank()) {
                vault.deleteSecret(slot.secretAlias)
            }
            dao.deleteApiSlot(slot.id)
            _transient.update { it.copy(bannerMessage = "Removed API slot '${slot.label}'.") }
        }
    }

    fun testApiSlot(slot: ApiSlotEntity) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val res = ai.testSlot(slot)
            _transient.update {
                it.copy(
                    isBusy = false,
                    apiTestResults = it.apiTestResults + (slot.id to res),
                    bannerMessage = "${slot.label}: ${res.statusLabel}"
                )
            }
        }
    }

    fun discoverSlotModels(slot: ApiSlotEntity) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val disc = ai.discoverModelsForSlot(slot)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = if (disc.success) {
                        "${slot.label}: Discovered ${disc.models.size} verified chat models."
                    } else {
                        "${slot.label} discovery (${disc.statusTag}): ${disc.errorDetail}"
                    }
                )
            }
        }
    }

    fun selectSlotModel(slot: ApiSlotEntity, newModelId: String) {
        if (newModelId.isBlank()) return
        viewModelScope.launch {
            dao.upsertApiSlot(slot.copy(modelId = newModelId.trim(), lastTestStatus = "NOT_TESTED"))
            _transient.update { it.copy(bannerMessage = "${slot.label} switched to $newModelId.") }
        }
    }

    fun setActivePrimarySlot(slotId: String) {
        viewModelScope.launch {
            settingsStore.updateActivePrimarySlot(slotId)
            _transient.update { it.copy(bannerMessage = "Updated active primary AI provider.") }
        }
    }

    fun analyzeOllamaUrl(url: String): OllamaHostMode = ai.analyzeOllamaUrl(url)

    fun getMaskedKeyPreview(alias: String): String = vault.maskedPreview(alias)

    fun saveCloudBackendUrl(url: String) {
        viewModelScope.launch {
            settingsStore.updateCloudBackendUrl(url)
            checkCloudBackend()
        }
    }

    fun checkCloudBackend() {
        viewModelScope.launch {
            val res = cloudClient.checkHealth(settings.value.cloudBackendUrl)
            _transient.update { it.copy(cloudStatus = res) }
        }
    }

    fun saveTelemetryAndSpendSettings(otlpUrl: String, spendLimitUsd: Double, localOllamaFallback: Boolean) {
        viewModelScope.launch {
            settingsStore.updateTelemetryUrl(otlpUrl)
            settingsStore.updateSpendLimit(spendLimitUsd)
            settingsStore.updateLocalFallback(localOllamaFallback)
            refreshResourceSnapshot()
            _transient.update { it.copy(bannerMessage = "Telemetry & Spend Limit ($$spendLimitUsd/mo) updated.") }
        }
    }

    fun updateConcurrencySetting(limit: Int) {
        viewModelScope.launch {
            settingsStore.updateMaxConcurrency(limit)
            _transient.update { it.copy(bannerMessage = "Max task concurrency limit updated to $limit.") }
        }
    }

    fun toggleBackgroundSync(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateBackgroundSync(enabled)
            if (enabled) {
                AetherSyncWorker.schedule(app)
                AetherForegroundService.start(app, "Aether AI autonomous sync active")
            } else {
                AetherSyncWorker.cancel(app)
                AetherForegroundService.stop(app)
            }
        }
    }

    fun updateRoutingPreferences(pakistanFocus: Boolean, autoFailover: Boolean, prioritizeFree: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePakistanFocus(pakistanFocus)
            settingsStore.updateAutoFailover(autoFailover)
            settingsStore.updatePrioritizeFree(prioritizeFree)
        }
    }

    fun recordBrowserVerification(url: String, title: String, actionType: String, selector: String, result: String, ok: Boolean) {
        viewModelScope.launch {
            dao.insertBrowserHistory(
                BrowserHistoryEntity(
                    id = UUID.randomUUID().toString(),
                    url = url,
                    title = title,
                    actionType = actionType,
                    targetSelector = selector,
                    verificationResult = result,
                    verifiedSuccess = ok
                )
            )
        }
    }

    fun addBrowserTab(title: String, url: String) {
        _transient.update { state ->
            val newTab = BrowserTabState("tab_${System.currentTimeMillis()}", title.ifBlank { "Tab" }, url)
            val list = state.browserTabs + newTab
            state.copy(browserTabs = list, activeBrowserTabIndex = list.lastIndex)
        }
    }

    fun selectBrowserTab(index: Int) {
        _transient.update { it.copy(activeBrowserTabIndex = index.coerceIn(0, (it.browserTabs.size - 1).coerceAtLeast(0))) }
    }

    fun setAutomationArmed(armed: Boolean) {
        AutomationTelemetryBus.setAutomationArmed(armed)
        if (armed) {
            AetherForegroundService.start(app, "User-authorized Android automation active")
        } else {
            AetherForegroundService.stop(app)
        }
    }

    // --- PAPERCLIP ORCHESTRATION ACTIONS ---

    fun getPaperclipTokenPreview(): String = vault.maskedPreview(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)

    fun savePaperclipConfiguration(
        bearerTokenPlaintext: String,
        budgetMonthlyCents: Int,
        defaultAdapter: String
    ) {
        viewModelScope.launch {
            if (bearerTokenPlaintext.isNotBlank()) {
                vault.saveSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS, bearerTokenPlaintext.trim())
            }
            settingsStore.updatePaperclipSettings(true, budgetMonthlyCents, defaultAdapter)
            val token = vault.getSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)
            paperclipCoordinator.updateBudgetCap(budgetMonthlyCents, settings.value.cloudBackendUrl, token)
            syncPaperclipCompany()
            _transient.update { it.copy(bannerMessage = "Paperclip control plane config saved (token encrypted in Keystore).") }
        }
    }

    fun syncPaperclipCompany() {
        viewModelScope.launch {
            val cur = settings.value
            val token = vault.getSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)
            val status = paperclipCoordinator.refreshFromCloudOrLocal(
                cloudBaseUrl = cur.cloudBackendUrl,
                bearerToken = token,
                budgetMonthlyCents = cur.paperclipBudgetMonthlyCents
            )
            _transient.update { it.copy(paperclipStatus = status) }
        }
    }

    fun createAndRunPaperclipIssue(
        title: String,
        description: String,
        department: String,
        workflowType: PaperclipWorkflowType,
        requiresApproval: Boolean
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val token = vault.getSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)
            val res = paperclipCoordinator.createIssueAndOptionalHeartbeat(
                title = title,
                description = description.ifBlank { title },
                department = department,
                workflowType = workflowType,
                requiresApproval = requiresApproval,
                runImmediateHeartbeat = !requiresApproval,
                emergencyStopActive = cur.emergencyStopActive,
                cloudBaseUrl = cur.cloudBackendUrl,
                bearerToken = token
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = res.fold(
                        onSuccess = { iss -> "Paperclip ${iss.identifier} executed (${iss.status})." },
                        onFailure = { err -> "Paperclip blocked: ${err.message}" }
                    )
                )
            }
        }
    }

    fun triggerPaperclipHeartbeat(agentId: String, issueId: String? = null) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val token = vault.getSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)
            val run = paperclipCoordinator.executeHeartbeat(
                agentId = agentId,
                issueId = issueId,
                emergencyStopActive = cur.emergencyStopActive,
                cloudBaseUrl = cur.cloudBackendUrl,
                bearerToken = token
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Heartbeat [${run.status}]: ${run.summary}"
                )
            }
        }
    }

    fun assignPaperclipAdapter(agentId: String, adapterType: PaperclipAdapterType) {
        viewModelScope.launch {
            val cur = settings.value
            val token = vault.getSecret(PaperclipEngineClient.KEYSTORE_PAPERCLIP_TOKEN_ALIAS)
            paperclipCoordinator.assignAgentAdapter(agentId, adapterType, cur.cloudBackendUrl, token)
            _transient.update { it.copy(bannerMessage = "Assigned $agentId to Paperclip adapter ${adapterType.displayName}.") }
        }
    }

    // --- LANGUAGE, MARKET RESEARCH, SELF-HEALING, UPGRADES & GITHUB CI/CD ---

    fun setCeoLanguage(language: com.example.data.preferences.CeoLanguage) {
        viewModelScope.launch {
            settingsStore.updateLanguagePreference(language)
            val msg = when (language) {
                com.example.data.preferences.CeoLanguage.URDU -> "CEO کی زبان اردو پر سیٹ کر دی گئی ہے۔"
                com.example.data.preferences.CeoLanguage.ROMAN_URDU -> "CEO ki zubaan Roman Urdu par set kar di gayi hai."
                com.example.data.preferences.CeoLanguage.ENGLISH -> "CEO language set to English."
            }
            _transient.update { it.copy(bannerMessage = msg) }
        }
    }

    fun runMarketResearchSweep() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true, bannerMessage = "Scanning 15 earning domains with Pakistan eligibility...") }
            val cur = settings.value
            val ghToken = vault.getSecret(com.example.github.GitHubAutonomousClient.GITHUB_PAT_ALIAS)
            val hfToken = vault.getSecret("hf_token")
            val opportunities = com.example.research.ResearchDomain.entries.flatMap { domain ->
                marketResearch.researchDomainOpportunities(
                    domain = domain,
                    pakistanFocus = cur.pakistanFocusEnabled,
                    githubToken = ghToken,
                    hfToken = hfToken
                )
            }
            val verifiedCount = opportunities.count { it.epistemicTag == "VERIFIED_FACT" }
            val msg = when (cur.languagePreference) {
                com.example.data.preferences.CeoLanguage.URDU ->
                    "مارکیٹ ریسرچ مکمل: ${opportunities.size} مواقع ریکارڈ کیے گئے ($verifiedCount آن لائن تصدیق شدہ)۔"
                com.example.data.preferences.CeoLanguage.ROMAN_URDU ->
                    "Market research mukammal: ${opportunities.size} opportunities record huin ($verifiedCount online verified)."
                com.example.data.preferences.CeoLanguage.ENGLISH ->
                    "Market research sweep complete: ${opportunities.size} opportunities recorded ($verifiedCount verified online)."
            }
            _transient.update { it.copy(isBusy = false, bannerMessage = msg) }
        }
    }

    fun runSelfHealingDiagnostics() {
        viewModelScope.launch {
            val cur = settings.value
            val res = selfHealing.runFullDiagnostics(cur.monthlySpendLimitUsd, cur.languagePreference)
            _transient.update { it.copy(diagnosticSummary = res, bannerMessage = res.summaryReport) }
            refreshCapabilitiesAudit()
        }
    }

    fun testSelfHealingRecoveryCycle(simulateFailureFirst: Boolean = false) {
        viewModelScope.launch {
            val cur = settings.value
            val incident = selfHealing.reportAndHeal(
                component = if (simulateFailureFirst) "UnrecoverableWorkerTest" else "AiGatewayConnectivity",
                error = IllegalStateException(if (simulateFailureFirst) "Simulated health-check failure" else "Transient HTTP 429 rate-limit test"),
                severity = "MEDIUM",
                language = cur.languagePreference,
                recoveryActionDescription = "Exponential backoff retry + DB/slot verification",
                recoveryAction = { !simulateFailureFirst },
                healthCheck = { !simulateFailureFirst }
            )
            val diag = selfHealing.runFullDiagnostics(cur.monthlySpendLimitUsd, cur.languagePreference)
            _transient.update { it.copy(diagnosticSummary = diag, bannerMessage = incident.romanUrduReport) }
        }
    }

    fun inspectLocalUpdateCompatibility() {
        viewModelScope.launch {
            val installed = com.example.upgrade.SelfUpgradingEngine.inspectInstalledApk(app)
            val compat = com.example.upgrade.SelfUpgradingEngine.diagnoseNoUninstallCompatibility(
                installed = installed,
                candidatePackageId = com.example.upgrade.SelfUpgradingEngine.EXPECTED_APPLICATION_ID,
                candidateSha1 = com.example.upgrade.SelfUpgradingEngine.EXPECTED_SIGNING_SHA1,
                candidateSha256 = com.example.upgrade.SelfUpgradingEngine.EXPECTED_SIGNING_SHA256,
                candidateVersionCode = maxOf(installed.versionCode, 2L),
                candidateIsDebug = installed.isDebuggable,
                language = settings.value.languagePreference
            )
            _transient.update {
                it.copy(installedApkInfo = installed, compatibilityReport = compat)
            }
        }
    }

    fun preparePreUpdateBackup() {
        viewModelScope.launch {
            val record = com.example.upgrade.SelfUpgradingEngine.createPreUpdateBackup(backupManager, dao)
            _transient.update {
                it.copy(
                    bannerMessage = if (record != null) {
                        "Pre-Update Encrypted Backup verified: ${record.fileName} (${record.recordCount} records, SHA-256 ${record.sha256Checksum.take(10)}...)"
                    } else {
                        "Pre-Update Backup failed."
                    }
                )
            }
        }
    }

    fun checkForAppUpdate() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cur = settings.value
            val res = com.example.upgrade.SelfUpgradingEngine.checkRemoteUpdate(
                context = app,
                githubClient = githubClient,
                ownerRepo = cur.githubRepository,
                language = cur.languagePreference
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    installedApkInfo = res.installed,
                    remoteUpdateResult = res,
                    bannerMessage = res.localizedSummary
                )
            }
        }
    }

    fun getGitHubPatPreview(): String = vault.maskedPreview(com.example.github.GitHubAutonomousClient.GITHUB_PAT_ALIAS)

    fun saveGitHubConfiguration(patPlaintext: String, repoSlug: String) {
        verifyAndSaveGitHubToken(patPlaintext, repoSlug)
    }

    fun verifyAndSaveGitHubToken(patPlaintext: String, repoSlug: String) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val cleanRepo = repoSlug.trim().ifBlank { com.example.github.GitHubAutonomousClient.DEFAULT_REPOSITORY }
            settingsStore.updateGithubRepository(cleanRepo)
            if (patPlaintext.isNotBlank()) {
                vault.saveSecret(com.example.github.GitHubAutonomousClient.GITHUB_PAT_ALIAS, patPlaintext.trim())
            }
            val verification = githubClient.verifyTokenAndPermissions(cleanRepo, settings.value.languagePreference)
            val isSuccess = verification.status == com.example.github.GitHubCallStatus.OK
            val runs = if (isSuccess) githubClient.fetchWorkflowRuns(cleanRepo) else null
            _transient.update {
                it.copy(
                    isBusy = false,
                    githubRepoInfo = verification,
                    tokenVerificationSuccess = isSuccess,
                    tokenVerificationMessage = verification.message,
                    bannerMessage = if (runs != null) "${verification.message} | ${runs.message}" else verification.message
                )
            }
            refreshCapabilitiesAudit()
        }
    }

    fun syncGitHubCiStatus() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val repo = settings.value.githubRepository
            val info = githubClient.inspectRepository(repo)
            val runs = githubClient.fetchWorkflowRuns(repo)
            _transient.update {
                it.copy(
                    isBusy = false,
                    githubRepoInfo = info,
                    bannerMessage = "${info.message} | ${runs.message}"
                )
            }
        }
    }

    fun dispatchGitHubBuild(workflowFile: String = "build-apk.yml") {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val repo = settings.value.githubRepository
            val branch = _transient.value.githubRepoInfo?.defaultBranch ?: "main"
            val dispatch = githubClient.dispatchWorkflow(repo, workflowFile, branch)
            _transient.update { it.copy(isBusy = false, bannerMessage = dispatch.message) }
        }
    }

    fun fetchAndVerifyActionsRelease() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val (res, detailMsg) = com.example.upgrade.SelfUpgradingEngine.fetchAndVerifyReleaseInfoDetailed(
                context = app,
                dao = dao,
                githubClient = githubClient,
                ownerRepo = settings.value.githubRepository,
                language = settings.value.languagePreference
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    runtimeReleaseComparison = res,
                    releaseInfoFetchMessage = detailMsg,
                    bannerMessage = detailMsg
                )
            }
        }
    }

    fun approveTrustedFingerprint(newSha1: String, newSha256: String) {
        viewModelScope.launch {
            val updated = com.example.upgrade.SigningFingerprintVerifier.approveChangedTrustedFingerprint(
                dao = dao,
                newSha1Raw = newSha1,
                newSha256Raw = newSha256
            )
            _transient.update {
                it.copy(
                    bannerMessage = updated?.lastStatusMessage ?: "Approved trusted signing identity update."
                )
            }
        }
    }

    fun inspectRunFailureAndProposeFix(runId: Long) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val summary = githubClient.readRunFailureReport(
                ownerRepo = settings.value.githubRepository,
                runId = runId,
                language = settings.value.languagePreference
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    runFailureSummary = summary,
                    bannerMessage = summary.localizedSummary
                )
            }
        }
    }

    fun proposeCeoBranchFix(
        shortTaskName: String,
        filePath: String,
        updatedContent: String,
        commitMessage: String,
        prTitle: String,
        prBody: String
    ) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val pr = githubClient.proposeBranchFixAndPr(
                ownerRepo = settings.value.githubRepository,
                shortTaskName = shortTaskName,
                filePath = filePath,
                updatedContent = updatedContent,
                commitMessage = commitMessage,
                prTitle = prTitle,
                prBody = prBody
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    proposedPrResult = pr,
                    bannerMessage = pr.message
                )
            }
        }
    }

    fun readGitHubSourceFile(path: String, ref: String? = null) {
        if (path.isBlank()) return
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val res = githubClient.readRepoFile(
                ownerRepo = settings.value.githubRepository,
                path = path.trim(),
                ref = ref?.trim()?.takeIf { it.isNotBlank() }
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    inspectedSourceFile = res,
                    bannerMessage = res.message
                )
            }
        }
    }

    fun commitFixOnExistingBranch(
        branchName: String,
        filePath: String,
        updatedContent: String,
        commitMessage: String,
        triggerCi: Boolean = true
    ) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val repo = settings.value.githubRepository
            val res = githubClient.proposeFixCommitOnSameBranch(
                ownerRepo = repo,
                existingBranch = branchName,
                filePath = filePath,
                updatedContent = updatedContent,
                commitMessage = commitMessage,
                forcePush = false
            )
            val finalMsg = if (triggerCi && res.status == com.example.github.GitHubCallStatus.OK) {
                val targetBranch = branchName.trim().removePrefix("refs/heads/")
                val dispatch = githubClient.dispatchWorkflow(repo, "build-apk.yml", targetBranch)
                "${res.message} | ${dispatch.message}"
            } else {
                res.message
            }
            _transient.update {
                it.copy(isBusy = false, bannerMessage = finalMsg)
            }
        }
    }

    fun listOpenPullRequests() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val res = githubClient.listPullRequests(settings.value.githubRepository)
            _transient.update {
                it.copy(
                    isBusy = false,
                    openPullRequests = res.pullRequests,
                    bannerMessage = res.message
                )
            }
        }
    }

    /**
     * PR Merge is strictly Type-B (Approval Queue only):
     * Calling without prior human approval queues an ApprovalRequestEntity in Security Center
     * and blocks merge until resolved via resolveApproval(request, approved = true).
     */
    fun mergePullRequest(pullNumber: Int, commitTitle: String = "", approvalGranted: Boolean = false) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val res = githubClient.mergePullRequest(
                ownerRepo = settings.value.githubRepository,
                pullNumber = pullNumber,
                commitTitle = commitTitle.ifBlank { "Merge verified PR #$pullNumber" },
                approvalGranted = approvalGranted
            )
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = res.message
                )
            }
        }
    }

    fun registerOrUpgradeToolViaPr(
        id: String?,
        name: String,
        category: String,
        version: String,
        sourceUrl: String,
        licenseName: String,
        permissions: List<String>,
        dependencies: List<String>,
        securityReviewNote: String,
        prUrlOrBranch: String,
        ciSandboxRunId: Long,
        testsPassedInCi: Boolean,
        description: String
    ) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val res = toolRegistry.registerOrUpgradeToolViaPr(
                id = id,
                name = name,
                category = category,
                version = version,
                sourceUrl = sourceUrl,
                licenseName = licenseName,
                permissions = permissions,
                dependencies = dependencies,
                securityReviewNote = securityReviewNote,
                prUrlOrBranch = prUrlOrBranch,
                ciSandboxRunId = ciSandboxRunId,
                testsPassedInCi = testsPassedInCi,
                description = description
            )
            _transient.update {
                it.copy(isBusy = false, bannerMessage = res.message)
            }
        }
    }

    fun recordToolHealthCheck(toolId: String, healthy: Boolean, note: String) {
        viewModelScope.launch {
            val updated = toolRegistry.recordHealthCheck(toolId, healthy, note)
            if (updated != null) {
                _transient.update { it.copy(bannerMessage = "${updated.name}: Health updated to ${updated.healthStatus}.") }
            }
        }
    }

    fun deleteTool(toolId: String) {
        viewModelScope.launch {
            toolRegistry.deleteTool(toolId)
            _transient.update { it.copy(bannerMessage = "Tool $toolId removed from active registry.") }
        }
    }

    fun refreshCapabilitiesAudit() {
        viewModelScope.launch {
            val items = requirementsManager.getManagedRequirements()
            val summary = requirementsManager.auditRequirements(settings.value.languagePreference)
            _transient.update { it.copy(requirementsItems = items, requirementsAuditSummary = summary) }
        }
    }

    // --- MONEY MATRIX ACTIONS ---
    fun seedMoneyMatrixIfEmpty() {
        viewModelScope.launch {
            dramaEngine.seedInitialDramaTasksIfEmpty()
            adsEngine.seedInitialAdTasksIfEmpty()
            reviewEngine.seedInitialReviewOpportunitiesIfEmpty()
            discoveryEngine.seedInitialGlobalPlatformsIfEmpty()
            mmAccountManager.seedInitialAccountsIfEmpty()
            mmCeoOrchestrator.seedInitialReportsIfEmpty()
        }
    }

    fun recordDramaWatchProgress(taskId: String, additionalSeconds: Int) {
        viewModelScope.launch {
            val updated = dramaEngine.recordWatchProgress(taskId, additionalSeconds)
            if (updated != null) {
                _transient.update { it.copy(bannerMessage = "Drama watch progress recorded: ${updated.watchedSeconds}s watched (${updated.status}).") }
            }
        }
    }

    fun confirmDramaRewardCredit(taskId: String, receiptReference: String = "") {
        viewModelScope.launch {
            val credited = dramaEngine.confirmRewardCredit(taskId, receiptReference)
            if (credited != null) {
                _transient.update { it.copy(bannerMessage = "Drama reward credited: ${credited.rewardAmount} ${credited.rewardCurrency}!") }
            }
        }
    }

    fun recordAdTaskCompletion(taskId: String) {
        viewModelScope.launch {
            val completed = adsEngine.recordAdTaskCompletion(taskId)
            if (completed != null) {
                _transient.update { it.copy(bannerMessage = "Ad task completed: +$${completed.rewardAmountUsd} credited (${completed.dailyCompletedCount}/${completed.dailyLimitCount}).") }
            } else {
                _transient.update { it.copy(bannerMessage = "Ad task blocked: Platform stopped paying or scam risk.") }
            }
        }
    }

    fun updateAdPlatformPayingStatus(taskId: String, newStatus: String, reason: String) {
        viewModelScope.launch {
            val updated = adsEngine.updatePlatformPayingStatus(taskId, newStatus, reason)
            if (updated != null) {
                _transient.update { it.copy(bannerMessage = "Updated ${updated.platformName} to $newStatus.") }
            }
        }
    }

    fun assignAndDraftReviewOutline(oppId: String, outline: String) {
        viewModelScope.launch {
            val updated = reviewEngine.assignAndDraftOutline(oppId, outline)
            if (updated != null) {
                _transient.update { it.copy(bannerMessage = "Review outline drafted for ${updated.title}.") }
            }
        }
    }

    fun updateReviewSubmissionStatus(oppId: String, newStatus: String, notes: String = "") {
        viewModelScope.launch {
            val updated = reviewEngine.updateSubmissionStatus(oppId, newStatus, notes)
            if (updated != null) {
                _transient.update { it.copy(bannerMessage = "Review ${updated.title} status updated to $newStatus.") }
            }
        }
    }

    fun registerEvaluatedPlatform(platform: com.example.moneymatrix.data.MoneyMatrixGlobalPlatformEntity) {
        viewModelScope.launch {
            discoveryEngine.registerEvaluatedPlatform(platform)
            _transient.update { it.copy(bannerMessage = "Evaluated platform ${platform.name} registered (Score: ${platform.riskAndScamScore}%).") }
        }
    }

    fun registerMoneyMatrixAccount(
        platformId: String,
        platformName: String,
        email: String,
        username: String,
        secret: String,
        country: String = "Pakistan"
    ) {
        viewModelScope.launch {
            val acc = mmAccountManager.registerAccount(platformId, platformName, email, username, secret, country)
            _transient.update { it.copy(bannerMessage = "Account registered for ${acc.platformName} (Credentials encrypted in Keystore).") }
        }
    }

    fun requestKycVerificationApproval(accountId: String, documentType: String, reason: String) {
        viewModelScope.launch {
            val req = mmAccountManager.requestKycVerificationApproval(accountId, documentType, reason)
            if (req != null) {
                _transient.update { it.copy(bannerMessage = "KYC approval enqueued for Human CEO approval (${req.id}).") }
            }
        }
    }

    fun requestWithdrawalApproval(accountId: String, amountUsd: Double, method: String, dest: String) {
        viewModelScope.launch {
            val req = mmAccountManager.requestWithdrawalApproval(accountId, amountUsd, method, dest)
            if (req != null) {
                _transient.update { it.copy(bannerMessage = "Withdrawal request for $${String.format("%.2f", amountUsd)} enqueued for approval.") }
            }
        }
    }

    fun generateMoneyMatrixCeoReport(reportType: String = "DAILY") {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val report = mmCeoOrchestrator.generateExecutiveReport(reportType)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "CEO Executive Report generated: Net $${String.format("%.2f", report.totalNetUsd)} (Rs. ${String.format("%.0f", report.totalPkr)})."
                )
            }
        }
    }

    // --- GLOBAL AUTONOMOUS EARNING EMPIRE 2026 ACTIONS ---
    fun runGlobalDiscoverySweep(regionFilter: String = "ALL", categoryFilter: String = "ALL", countryCode: String = "PK") {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val ghToken = vault.getSecret("github_pat_token")
            val hfToken = vault.getSecret("huggingface_api_token")
            val sweep = mmGlobalDiscoveryEngine.runLiveDiscoverySweep(regionFilter, categoryFilter, countryCode, ghToken, hfToken)
            mmProfitRankingEngine.recalculateAndPersistRankings(countryCode)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Discovery sweep: ${sweep.githubMatches} GitHub, ${sweep.huggingFaceMatches} HF, ${sweep.officialSitesProbed} HTTPS probes."
                )
            }
        }
    }

    fun recalculateGlobalRankings(countryCode: String = "PK") {
        viewModelScope.launch {
            val ranked = mmProfitRankingEngine.recalculateAndPersistRankings(countryCode)
            _transient.update { it.copy(bannerMessage = "Recalculated 7-factor ranking for ${ranked.size} opportunities ($countryCode).") }
        }
    }

    fun toggleGlobalCategory(categoryId: String, enabled: Boolean) {
        viewModelScope.launch {
            mmCategoryRegistry.setCategoryEnabled(categoryId, enabled)
            _transient.update { it.copy(bannerMessage = "Category $categoryId ${if (enabled) "enabled" else "paused"}.") }
        }
    }

    fun registerCustomGlobalCategory(name: String, groupCode: String, subcategoriesCsv: String, agentRole: String) {
        viewModelScope.launch {
            val entity = mmCategoryRegistry.registerCustomCategory(name, groupCode, subcategoriesCsv, agentRole, subcategoriesCsv)
            _transient.update { it.copy(bannerMessage = "Registered category '${entity.displayName}'.") }
        }
    }

    fun verifyOfficialPlatform(
        platformName: String,
        officialUrl: String,
        countryCode: String,
        acceptsCountry: Boolean,
        availableWork: String,
        requiredSkills: String,
        paymentMethodsCsv: String,
        minPayoutUsd: Double,
        fees: String,
        schedule: String,
        terms: String,
        upfrontFeeRequired: Boolean
    ) {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val input = com.example.moneymatrix.engine.PlatformVerificationEngine.VerificationChecklistInput(
                platformId = "pv_${platformName.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                platformName = platformName,
                officialUrl = officialUrl,
                selectedCountryCode = countryCode,
                isGenuineEntity = !upfrontFeeRequired,
                acceptsSelectedCountry = acceptsCountry,
                registrationOpen = true,
                availableWork = availableWork,
                requiredSkills = requiredSkills,
                actualPaymentMethods = paymentMethodsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                minPayoutUsd = minPayoutUsd,
                feesDescription = fees,
                paymentSchedule = schedule,
                countryRestrictions = if (acceptsCountry) "Supported in $countryCode" else "Restricted in $countryCode",
                requiresIdVerification = true,
                permitsAiAssistedWork = "DISCLOSURE_REQUIRED",
                permitsAutomation = "OFFICIAL_API_ONLY",
                termsSummary = terms,
                supportedCountries = listOf(countryCode),
                supportedCurrencies = listOf("USD", "PKR"),
                taxDocumentation = "Verify W-8BEN / tax KYC",
                hasVerifiedOfficialUrl = officialUrl.startsWith("https://"),
                hasOfficialDocsAndTos = terms.isNotBlank(),
                upfrontFeeRequired = upfrontFeeRequired
            )
            val profile = mmVerificationEngine.verifyAndPersistPlatform(input, performLiveHttpProbe = true)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "${profile.platformName} verified: ${profile.confidenceLevel}"
                )
            }
        }
    }

    fun stageExecutionJob(
        opp: com.example.moneymatrix.data.DiscoveredOpportunityEntity,
        jobTitle: String,
        estHours: Double,
        estApiCostUsd: Double,
        deliverableNotes: String
    ) {
        viewModelScope.launch {
            val job = mmWorkExecutionEngine.stageExecutionJobFromOpportunity(opp, jobTitle, estHours, estApiCostUsd, deliverableNotes)
            _transient.update { it.copy(bannerMessage = "Staged execution job '${job.jobTitle}' -> ${job.matchedAgentRoleId}.") }
        }
    }

    fun advanceExecutionJob(jobId: String, nextStage: String, qaNotes: String = "", extRef: String = "", actualNetUsd: Double? = null) {
        viewModelScope.launch {
            val res = mmWorkExecutionEngine.advanceJobStage(jobId, nextStage, qaNotes, extRef, actualNetUsd)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { j -> "Job '${j.jobTitle}' updated to ${j.stage}." },
                        onFailure = { e -> "Job action blocked: ${e.message}" }
                    )
                )
            }
        }
    }

    fun createAiSoftwareVenture(name: String, model: String, need: String, competitors: String, spec: String, priceUsd: Double) {
        viewModelScope.launch {
            val venture = mmWorkExecutionEngine.createAiSoftwareVenture(name, model, need, competitors, spec, priceUsd)
            _transient.update { it.copy(bannerMessage = "AI Software Venture '${venture.productName}' created in ${venture.buildStatus}.") }
        }
    }

    fun advanceSoftwareVenture(id: String, targetStatus: String, qaSummary: String = "", docs: String = "", promo: String = "", verifiedSaleUsd: Double? = null) {
        viewModelScope.launch {
            val res = mmWorkExecutionEngine.advanceSoftwareVentureStage(id, targetStatus, qaSummary, docs, promo, null, verifiedSaleUsd)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { v -> "Venture '${v.productName}' updated to ${v.buildStatus}." },
                        onFailure = { e -> "Venture blocked: ${e.message}" }
                    )
                )
            }
        }
    }

    fun createContentPipelineItem(platform: String, niche: String, topic: String, outline: String, seo: String) {
        viewModelScope.launch {
            val res = mmWorkExecutionEngine.createContentPipelineItem(platform, niche, topic, outline, seo)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { c -> "Content item '${c.originalTopic}' drafted." },
                        onFailure = { e -> "Policy block: ${e.message}" }
                    )
                )
            }
        }
    }

    fun advanceContentPipelineItem(id: String, stage: String, copyrightStatus: String? = null, policyStatus: String? = null, verifiedRev: Double? = null) {
        viewModelScope.launch {
            val res = mmWorkExecutionEngine.updateContentPipelineStage(id, stage, copyrightStatus, policyStatus, null, verifiedRev)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { c -> "Content '${c.originalTopic}' -> ${c.productionStage}." },
                        onFailure = { e -> "Publish gate: ${e.message}" }
                    )
                )
            }
        }
    }

    fun prepareAccountOnboardingPackage(platformName: String, country: String, legalName: String, username: String, skills: String) {
        viewModelScope.launch {
            val res = mmAccountManager.prepareAccountRegistrationPackage(platformName, country, legalName, username, skills)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { pkg -> "Onboarding package ready for ${pkg.platformName} (${pkg.suggestedUsername}). Review KYC checklist & approve before registering." },
                        onFailure = { e -> e.message ?: "Blocked" }
                    )
                )
            }
        }
    }

    fun runDailyOperationsNow(countryCode: String = "PK") {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val run = mmWorkExecutionEngine.runDailyAutonomousOperations(selectedCountry = countryCode, runLiveNetwork = true)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Daily ops (${run.runDateLabel}): ${run.opportunitiesDiscovered} opps, ${run.platformsReverified} verified, ${run.activeJobsMonitored} active jobs."
                )
            }
        }
    }

    // --- ADVANCED REVENUE EXPANSION V2 ACTIONS ---
    fun recordPhysicalAiProgress(
        contractId: String,
        consentSigned: Boolean,
        piiRedacted: Boolean,
        submittedHours: Double,
        acceptedHours: Double,
        externalRef: String,
        settledUsd: Double
    ) {
        viewModelScope.launch {
            val res = mmExpansionV2Engine.recordPhysicalAiProgress(contractId, consentSigned, piiRedacted, submittedHours, acceptedHours, externalRef, settledUsd)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { p -> "Physical AI (${p.providerName}): ${p.stage}, Accepted=${p.acceptedFootageHours}h." },
                        onFailure = { e -> e.message ?: "Physical AI blocked" }
                    )
                )
            }
        }
    }

    fun prepareSecurityBountyReport(
        programId: String,
        targetDomain: String,
        authRef: String,
        severity: String,
        reportTitle: String
    ) {
        viewModelScope.launch {
            val res = mmExpansionV2Engine.prepareAuthorizedSecurityReport(programId, targetDomain, authRef, severity, reportTitle)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { s -> "Security disclosure queued for approval: ${s.platformName} (${s.submissionSeverity})." },
                        onFailure = { e -> e.message ?: "Security policy block" }
                    )
                )
            }
        }
    }

    fun createAgentMarketplaceListing(
        marketplace: String,
        category: String,
        title: String,
        agentRole: String,
        priceUsd: Double
    ) {
        viewModelScope.launch {
            val listing = mmExpansionV2Engine.createAndQueueMarketplaceListing(marketplace, category, title, agentRole, priceUsd)
            _transient.update { it.copy(bannerMessage = "AI Agent listing '${listing.listingTitle}' queued for CEO publish approval.") }
        }
    }

    fun evaluateAndSaveComputeNode(
        marketplace: String,
        nodeLabel: String,
        deviceClass: String,
        gpuModel: String,
        vramGb: Int,
        powerWatts: Int,
        kwhCostUsd: Double,
        hourlyRateUsd: Double,
        countryEligible: Boolean
    ) {
        viewModelScope.launch {
            val eval = mmExpansionV2Engine.evaluateComputeGpuNode(
                marketplaceName = marketplace,
                officialUrl = if (marketplace.contains("Salad", true)) "https://salad.com" else "https://vast.ai",
                nodeLabel = nodeLabel,
                deviceClass = deviceClass,
                gpuModel = gpuModel,
                vramGb = vramGb,
                systemRamGb = 32,
                storageGb = 500,
                hasDiscreteCudaGpu = deviceClass != "ANDROID_PHONE" && vramGb >= 6,
                networkMbps = 150,
                powerDrawWatts = powerWatts,
                electricityRatePerKwhUsd = kwhCostUsd,
                grossHourlyRateUsd = hourlyRateUsd,
                platformFeePct = 25.0,
                estimatedUptimePct = 0.75,
                countryEligible = countryEligible
            )
            dao.upsertComputeGpuNode(eval)
            _transient.update { it.copy(bannerMessage = "Compute evaluation (${eval.nodeLabel}): ${eval.recommendationVerdict} — ${eval.diagnosticReason}") }
        }
    }

    fun discoverGitHubBountiesNow() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val count = mmExpansionV2Engine.discoverLiveGitHubBounties(vault.getSecret("github_pat_token"))
            _transient.update { it.copy(isBusy = false, bannerMessage = "GitHub Bounty sweep inspected $count repositories (verify open issue funding before claim).") }
        }
    }

    fun advanceOpenSourceBounty(bountyId: String, stage: String, testsPassed: Boolean, originalVerified: Boolean, prUrl: String) {
        viewModelScope.launch {
            val res = mmExpansionV2Engine.advanceOpenSourceBounty(bountyId, stage, testsPassed, originalVerified, prUrl)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { b -> "OSS Bounty '${b.title}': ${b.stage}." },
                        onFailure = { e -> e.message ?: "OSS gate blocked" }
                    )
                )
            }
        }
    }

    fun registerGrantOrCredit(provider: String, title: String, url: String, category: String, valueUsd: Double, eligibility: String) {
        viewModelScope.launch {
            val grant = mmExpansionV2Engine.registerGrantOrCredit(provider, title, url, category, valueUsd, true, eligibility)
            _transient.update {
                it.copy(
                    bannerMessage = "Registered ${grant.fundingCategory}: ${grant.programTitle} (Counts as Cash: ${grant.countsAsWithdrawableCash})."
                )
            }
        }
    }

    fun evaluateSocialCompliance(programId: String, followers: Int, watchOrViews: Int, twoFactor: Boolean, strikes: Int, fakeCountryAttempt: Boolean) {
        viewModelScope.launch {
            val res = mmExpansionV2Engine.evaluateSocialAccountDiagnostics(programId, followers, watchOrViews, twoFactor, strikes, fakeCountryAttempt)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { p -> "${p.platformName} (${p.monitoredCountryCode}): ${p.accountComplianceStatus}." },
                        onFailure = { e -> e.message ?: "Compliance violation" }
                    )
                )
            }
        }
    }

    // --- BUSINESS EXPANSION V3 ACTIONS ---
    fun submitV3MarketplaceJob(
        marketplaceName: String,
        officialUrl: String,
        jobTitle: String,
        category: String,
        settlementAsset: String,
        budgetUsd: Double,
        feeUsd: Double,
        walletRef: String
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.prepareAndSubmitMarketplaceJob(
                marketplaceName = marketplaceName,
                officialUrl = officialUrl,
                jobTitle = jobTitle,
                category = category,
                assignedAgentRoleId = "mm_agent_freelance",
                settlementAsset = settlementAsset,
                budgetAmount = budgetUsd,
                estimatedFeeUsd = feeUsd,
                separateCryptoWalletRef = walletRef
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { j -> "Queued '${j.jobTitle}' (${j.marketplaceName}) for Human CEO approval." },
                        onFailure = { e -> e.message ?: "Marketplace submission blocked" }
                    )
                )
            }
        }
    }

    fun recordV3CryptoLedger(
        walletLabel: String,
        chain: String,
        symbol: String,
        jobId: String,
        txHash: String,
        tokenAmount: Double,
        estUsd: Double,
        convertUsd: Double,
        bankRef: String
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.recordCryptoReceiptAndConvertToCash(
                walletLabel, chain, symbol, jobId, txHash, tokenAmount, estUsd, convertUsd, bankRef
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { c -> "Crypto ledger ${c.assetSymbol}: ${c.riskFlag} (Settled Cash: ${c.countsAsSettledCashIncome})." },
                        onFailure = { e -> e.message ?: "Crypto ledger error" }
                    )
                )
            }
        }
    }

    fun issueV3ApiKeyAndMeter(
        apiProductId: String,
        customerName: String,
        plan: String,
        rpmLimit: Int,
        callsUsed: Int,
        bankPaidRef: String
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.issueMeteredApiKeyAndRecordUsage(
                apiProductId, customerName, plan, rpmLimit, callsUsed, callsUsed, bankPaidRef
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { k -> "Issued ${k.keyPreviewMasked} (${k.rateLimitRpm} RPM) | Invoice ${k.invoiceStatus} ($${String.format("%.2f", k.invoiceAmountUsd)})." },
                        onFailure = { e -> e.message ?: "API metering error" }
                    )
                )
            }
        }
    }

    fun requestV3ApiGoLive(apiProductId: String) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.publishApiProductForApproval(apiProductId)
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { p -> "API '${p.apiName}' queued for CEO Go-Live approval." },
                        onFailure = { e -> e.message ?: "Failed" }
                    )
                )
            }
        }
    }

    fun advanceV3SoftwareRelease(
        productId: String,
        stage: String,
        semver: String,
        testsPassed: Boolean,
        testSummary: String,
        docsReady: Boolean
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.advanceSoftwareProductRelease(
                productId, stage, semver, testsPassed, testSummary, docsReady
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { s -> "Software '${s.productName}' v${s.versionSemver} -> ${s.releaseStage}." },
                        onFailure = { e -> e.message ?: "Software gate blocked" }
                    )
                )
            }
        }
    }

    fun createV3AgencyProject(
        clientName: String,
        region: String,
        offering: String,
        quoteUsd: Double,
        monthlyUsd: Double,
        requestApproval: Boolean
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.createAgencyQuoteOrContract(
                clientName, region, offering, quoteUsd, monthlyUsd, requestApproval
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { a -> "Agency ${a.quotationNumber} (${a.projectStage}) saved." },
                        onFailure = { e -> e.message ?: "Agency blocked" }
                    )
                )
            }
        }
    }

    fun queueV3MediaAsset(
        title: String,
        mediaType: String,
        originNote: String,
        licenseTerms: String,
        copyrightClear: Boolean,
        noPii: Boolean,
        consentSigned: Boolean,
        priceUsd: Double
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.validateAndQueueMediaAsset(
                title, mediaType, originNote, licenseTerms, copyrightClear, noPii, consentSigned, priceUsd
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { m -> "Media '${m.assetTitle}' verified (Hash ${m.provenanceRecordHash.take(8)}) -> Approval queued." },
                        onFailure = { e -> e.message ?: "Media compliance block" }
                    )
                )
            }
        }
    }

    fun onboardV3SupportDesk(
        clientName: String,
        languagesCsv: String,
        retainerUsd: Double,
        privacyConsent: Boolean
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.onboardSupportDesk(
                clientName, languagesCsv, "Chat,Email,OrderTracking,FAQ,Tickets", retainerUsd, privacyConsent, true
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { d -> "Support Desk '${d.clientBusinessName}' queued (${d.serviceStatus})." },
                        onFailure = { e -> e.message ?: "Support privacy block" }
                    )
                )
            }
        }
    }

    fun advanceV3CrmDeal(
        clientName: String,
        channel: String,
        dealTitle: String,
        stage: String,
        quoteUsd: Double,
        humanApproved: Boolean
    ) {
        viewModelScope.launch {
            val res = mmExpansionV3Engine.advanceCrmDeal(
                null, clientName, channel, dealTitle, stage, quoteUsd, humanApproved
            )
            _transient.update {
                it.copy(
                    bannerMessage = res.fold(
                        onSuccess = { c -> "CRM '${c.clientName}' -> ${c.pipelineStage}." },
                        onFailure = { e -> e.message ?: "CRM approval gate" }
                    )
                )
            }
        }
    }

    fun recordV3FinancialLegal(
        category: String,
        countryCode: String,
        title: String,
        refNumber: String,
        assetType: String,
        amountUsd: Double
    ) {
        viewModelScope.launch {
            val rec = mmExpansionV3Engine.recordFinancialLegalItem(
                category, countryCode, title, refNumber, assetType, "USD", amountUsd
            )
            _transient.update {
                it.copy(bannerMessage = "V3 Ledger '${rec.title}': ${rec.status} (Settled PKR Income: ${rec.countsAsSettledPkrIncome}).")
            }
        }
    }

    fun runV3OpportunityHunterAndCeoReview() {
        viewModelScope.launch {
            _transient.update { it.copy(isBusy = true) }
            val hunt = mmExpansionV3Engine.runOpportunityHunterSweep(
                vault.getSecret("github_pat_token"),
                vault.getSecret("huggingface_api_token")
            )
            val ceoReview = mmCeoOrchestrator.generateAutonomousV3BusinessReview(mmExpansionV3Engine)
            _transient.update {
                it.copy(
                    isBusy = false,
                    bannerMessage = "Hunter found ${hunt.totalPersisted} opps (${hunt.officialSitesVerified} sites verified). Top V3 track: ${ceoReview.topMarginServiceTrack}."
                )
            }
        }
    }
}
