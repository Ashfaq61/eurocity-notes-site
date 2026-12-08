package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.KeystoreVault
import com.example.moneymatrix.data.MoneyMatrixAdTaskEntity
import com.example.moneymatrix.data.MoneyMatrixDramaTaskEntity
import com.example.moneymatrix.data.MoneyMatrixGlobalPlatformEntity
import com.example.moneymatrix.engine.AdsWatchingEngine
import com.example.moneymatrix.engine.DramaWatchingEngine
import com.example.moneymatrix.engine.GlobalCountryEngine
import com.example.moneymatrix.engine.GlobalPlatformDiscoveryEngine
import com.example.moneymatrix.engine.MoneyMatrixAccountManager
import com.example.moneymatrix.engine.MoneyMatrixCeoOrchestrator
import com.example.moneymatrix.engine.ProfitIntelligenceEngine
import com.example.moneymatrix.engine.ReviewEarningEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoneyMatrixUnitTests {

    private lateinit var dao: InMemoryAetherDao
    private lateinit var context: Context
    private lateinit var vault: KeystoreVault
    private lateinit var countryEngine: GlobalCountryEngine
    private lateinit var profitEngine: ProfitIntelligenceEngine
    private lateinit var dramaEngine: DramaWatchingEngine
    private lateinit var adsEngine: AdsWatchingEngine
    private lateinit var reviewEngine: ReviewEarningEngine
    private lateinit var discoveryEngine: GlobalPlatformDiscoveryEngine
    private lateinit var accountManager: MoneyMatrixAccountManager
    private lateinit var ceoOrchestrator: MoneyMatrixCeoOrchestrator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dao = InMemoryAetherDao()
        vault = KeystoreVault(context)
        countryEngine = GlobalCountryEngine()
        profitEngine = ProfitIntelligenceEngine(dao, countryEngine)
        dramaEngine = DramaWatchingEngine(dao)
        adsEngine = AdsWatchingEngine(dao)
        reviewEngine = ReviewEarningEngine(dao)
        discoveryEngine = GlobalPlatformDiscoveryEngine(dao)
        accountManager = MoneyMatrixAccountManager(dao, vault)
        ceoOrchestrator = MoneyMatrixCeoOrchestrator(dao, countryEngine, profitEngine)
    }

    // --- 1. DRAMA WATCHING EARNING ENGINE TESTS ---
    @Test
    fun `drama engine has known Pakistani and international platforms`() {
        val platforms = dramaEngine.getKnownDramaPlatforms()
        assertTrue(platforms.any { it.name.contains("Tamasha") && it.region == "Pakistan" })
        assertTrue(platforms.any { it.name.contains("Tapmad") && it.region == "Pakistan" })
        assertTrue(platforms.any { it.name.contains("SnackVideo") })
        assertTrue(platforms.any { it.name.contains("Swagbucks") })
        assertTrue(platforms.any { it.name.contains("MyPoints") })
    }

    @Test
    fun `drama engine seeds tasks and tracks legitimate watch progress`() = runTest {
        dramaEngine.seedInitialDramaTasksIfEmpty()
        val tasks = dao.getDramaTasksOnce()
        assertEquals(3, tasks.size)

        val first = tasks.first()
        assertEquals("AVAILABLE", first.status)

        // Log 5 minutes (300 seconds)
        val updated = dramaEngine.recordWatchProgress(first.id, 300)
        assertNotNull(updated)
        assertEquals(300, updated!!.watchedSeconds)
        assertEquals("IN_PROGRESS", updated.status)

        // Complete the drama task (durationMinutes * 60)
        val fullSeconds = first.durationMinutes * 60
        val completed = dramaEngine.recordWatchProgress(first.id, fullSeconds)
        assertNotNull(completed)
        assertEquals("WATCHED_AWAITING_CREDIT", completed!!.status)

        // Watch completion alone must never be treated as proof of payment.
        val withoutReceipt = dramaEngine.confirmRewardCredit(first.id, " ")
        assertNull(withoutReceipt)

        // Only a user-confirmed platform receipt/reference can reconcile the reward.
        val credited = dramaEngine.confirmRewardCredit(first.id, "platform-receipt-test-001")
        assertNotNull(credited)
        assertEquals("CREDITED", credited!!.status)
        assertTrue(credited.payoutEvidenceNote.contains("platform-receipt-test-001"))
    }

    @Test
    fun `drama engine calculates hourly rate accurately`() {
        val rate = dramaEngine.calculateHourlyRate(timeSpentMinutes = 30, earningsPkr = 150.0)
        assertEquals(300.0, rate, 0.01)
    }

    // --- 2. ADS WATCHING EARNING ENGINE TESTS ---
    @Test
    fun `ads engine calculates earnings per minute and enforces daily limits`() = runTest {
        val epm = adsEngine.calculateEarningsPerMinute(rewardUsd = 0.03, viewingTimeSeconds = 60)
        assertEquals(0.03, epm, 0.001)

        adsEngine.seedInitialAdTasksIfEmpty()
        val adTasks = dao.getAdTasksOnce()
        assertTrue(adTasks.isNotEmpty())

        val task = adTasks.first()
        val completed = adsEngine.recordAdTaskCompletion(task.id)
        assertNotNull(completed)
        assertEquals(1, completed!!.dailyCompletedCount)
        // Completing a view is not the same as the platform crediting money.
        assertEquals("PENDING_APPROVAL", completed.status)
    }

    @Test
    fun `ads engine blocks execution on scam ad networks`() = runTest {
        val scamTask = MoneyMatrixAdTaskEntity(
            id = "ad_scam_test",
            platformName = "Deadbeat Ad Network",
            officialUrl = "https://deadbeat-scam.com",
            adFormat = "PTC",
            rewardAmountUsd = 0.01,
            viewingTimeSeconds = 30,
            earningsPerMinuteUsd = 0.02,
            dailyLimitCount = 10,
            dailyCompletedCount = 0,
            status = "AVAILABLE",
            platformPayingStatus = "STOPPED_PAYING_SCAM"
        )
        dao.upsertAdTask(scamTask)

        val result = adsEngine.recordAdTaskCompletion("ad_scam_test")
        assertNull("Execution must be blocked for STOPPED_PAYING_SCAM platforms", result)
    }

    // --- 3. REVIEW EARNING ENGINE TESTS ---
    @Test
    fun `review engine generates compliant outline with mandatory disclosure`() {
        val outline = reviewEngine.generateCompliantReviewOutline(
            productName = "Aether Mobile App",
            category = "USABILITY_TESTING",
            keyPros = listOf("Clean UI", "Instant JazzCash payout"),
            keyCons = listOf("Needs dark mode toggle"),
            testConditions = "Android 14 on Pixel 7",
            honestVerdict = "High utility platform."
        )
        assertTrue(outline.contains("### [AUTHENTIC REVIEW & TEST REPORT]"))
        assertTrue(outline.contains("MANDATORY DISCLOSURE"))
        assertTrue(outline.contains("Clean UI"))
        assertTrue(outline.contains("Needs dark mode toggle"))
    }

    @Test
    fun `review engine transitions through workflow statuses`() = runTest {
        reviewEngine.seedInitialReviewOpportunitiesIfEmpty()
        val opps = dao.getReviewOpportunitiesOnce()
        assertTrue(opps.isNotEmpty())

        val opp = opps.first()
        assertEquals("DISCOVERED", opp.submissionStatus)

        val drafted = reviewEngine.assignAndDraftOutline(opp.id, "Sample outline text")
        assertNotNull(drafted)
        assertEquals("OUTLINE_DRAFTED", drafted!!.submissionStatus)

        val submitted = reviewEngine.updateSubmissionStatus(opp.id, "SUBMITTED")
        assertEquals("SUBMITTED", submitted!!.submissionStatus)

        val approved = reviewEngine.updateSubmissionStatus(opp.id, "APPROVED")
        assertEquals("APPROVED", approved!!.submissionStatus)
    }

    // --- 4. GLOBAL PLATFORM DISCOVERY ENGINE TESTS ---
    @Test
    fun `discovery engine validates 16 categories and 12 metadata fields`() = runTest {
        assertEquals(16, discoveryEngine.canonicalCategories.size)
        discoveryEngine.seedInitialGlobalPlatformsIfEmpty()
        val platforms = dao.getGlobalPlatformsOnce()
        assertTrue(platforms.size >= 5)

        val tamasha = platforms.first { it.id == "gp_tamasha" }
        assertEquals("DRAMA_WATCHING", tamasha.category)
        assertTrue(tamasha.acceptsPakistan)
        assertTrue(tamasha.paymentMethodsCsv.contains("JAZZCASH"))
        assertNotNull(tamasha.officialWebsite)
        assertNotNull(tamasha.registrationRequirements)
        assertNotNull(tamasha.ageRequirements)
        assertNotNull(tamasha.earningMethod)
        assertNotNull(tamasha.actualPayoutEvidence)
        assertNotNull(tamasha.userReviewsAndComplaints)
        assertNotNull(tamasha.termsAndConditionsSummary)
        assertNotNull(tamasha.apiAvailability)
        assertTrue(tamasha.riskAndScamScore >= 90.0)
    }

    @Test
    fun `discovery engine flags advance-fee deposit scams with zero score`() {
        val (score, status) = discoveryEngine.evaluatePlatformRisk(
            hasPayoutProof = false,
            requiresUpfrontDeposit = true,
            realisticEarningRate = false,
            supportedPaymentMethods = emptyList(),
            userComplaintRatio = 0.9
        )
        assertEquals(0.0, score, 0.0)
        assertTrue(status.contains("SCAM_ALERT"))
    }

    // --- 5. GLOBAL COUNTRY ENGINE TESTS ---
    @Test
    fun `country engine converts currencies across USD, PKR, GBP, EUR, AED, SAR`() {
        val usdInPkr = countryEngine.convertToPkr(10.0, "USD")
        assertEquals(2785.0, usdInPkr, 1.0)

        val pkrInUsd = countryEngine.convertToUsd(2785.0, "PKR")
        assertEquals(10.0, pkrInUsd, 0.05)

        val aedInUsd = countryEngine.convertToUsd(100.0, "AED")
        assertEquals(27.2, aedInUsd, 0.1)

        val gbpInUsd = countryEngine.convertToUsd(100.0, "GBP")
        assertEquals(127.5, gbpInUsd, 0.1)
    }

    @Test
    fun `country engine enforces zero-VPN anti-spoofing policy`() {
        val vpnActive = countryEngine.validateZeroVpnCompliance(isVpnOrProxyActive = true)
        assertFalse(vpnActive.isCompliant)
        assertTrue(vpnActive.warningUrdu.contains("وی پی این"))
        assertTrue(vpnActive.warningEnglish.contains("VPN/Proxy detected"))

        val honest = countryEngine.validateZeroVpnCompliance(isVpnOrProxyActive = false)
        assertTrue(honest.isCompliant)
    }

    // --- 6. AUTONOMOUS ACCOUNT MANAGER TESTS ---
    @Test
    fun `account manager encrypts secrets in Keystore and enqueues human approvals`() = runTest {
        val account = accountManager.registerAccount(
            platformId = "gp_test",
            platformName = "Test Earn Platform",
            accountEmail = "user@test.org",
            username = "aether_earner_99",
            rawPasswordOrSecret = "super_secret_token_12345",
            country = "Pakistan"
        )
        assertNotNull(account)
        assertTrue(account.maskedUsername.contains("***"))
        assertEquals("super_secret_token_12345", vault.getSecret(account.credentialSecretAlias))

        // Request KYC approval (must enqueue ApprovalRequestEntity)
        val kycApproval = accountManager.requestKycVerificationApproval(
            accountId = account.id,
            documentType = "CNIC",
            justification = "Required for JazzCash payout unlock"
        )
        assertNotNull(kycApproval)
        assertEquals("KYC_IDENTITY_VERIFICATION", kycApproval!!.actionType)
        assertEquals("PENDING", kycApproval.status)

        // Request Withdrawal approval (must enqueue ApprovalRequestEntity)
        val wdApproval = accountManager.requestWithdrawalApproval(
            accountId = account.id,
            amountUsd = 25.0,
            payoutMethod = "JazzCash",
            destinationDetails = "0300-1234567"
        )
        assertNotNull(wdApproval)
        assertEquals("FINANCIAL_TRANSACTION_WITHDRAWAL", wdApproval!!.actionType)
        assertEquals("PENDING", wdApproval.status)
    }

    // --- 7. PROFIT INTELLIGENCE ENGINE TESTS ---
    @Test
    fun `profit intelligence engine deducts fees and computes ROE`() {
        val net = profitEngine.calculateNetProfit(
            grossUsd = 100.0,
            platformFeePercent = 10.0, // 10% cut
            fixedWithdrawalFeeUsd = 2.0 // $2 wire fee
        )
        assertEquals(88.0, net.netUsd, 0.01)
        assertEquals(88.0, net.profitMarginPercentage, 0.01)

        val roe = profitEngine.calculateRoe(netUsd = 88.0, hoursSpent = 4.0)
        assertEquals(22.0, roe, 0.01)
    }

    // --- 8. MONEY MATRIX CEO ORCHESTRATOR TESTS ---
    @Test
    fun `ceo orchestrator coordinates 15 specialist agents and generates executive report`() = runTest {
        val workforce = ceoOrchestrator.specialistWorkforce
        assertEquals("Must specify all 15 Money Matrix Specialist AI Agents", 15, workforce.size)

        val departments = workforce.map { it.department }.toSet()
        assertEquals(15, departments.size)

        // Seed baseline data
        dramaEngine.seedInitialDramaTasksIfEmpty()
        adsEngine.seedInitialAdTasksIfEmpty()
        reviewEngine.seedInitialReviewOpportunitiesIfEmpty()
        discoveryEngine.seedInitialGlobalPlatformsIfEmpty()

        val report = ceoOrchestrator.generateExecutiveReport("DAILY")
        assertNotNull(report)
        assertTrue(report.totalNetUsd >= 0.0)
        assertTrue(report.totalPkr >= 0.0)
        assertTrue(report.hoursSpent > 0.0)
        assertTrue(report.executiveSummary.contains("CEO Strategic Directive"))
    }
}
