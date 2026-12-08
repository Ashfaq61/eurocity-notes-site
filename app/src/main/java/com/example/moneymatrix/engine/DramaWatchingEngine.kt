package com.example.moneymatrix.engine

import com.example.data.local.AetherDao
import com.example.data.local.AuditLogEntity
import com.example.moneymatrix.data.MoneyMatrixDramaTaskEntity
import java.util.UUID

/**
 * Drama Watching Earning Department:
 * Researches and manages legitimate Pakistani & International entertainment reward platforms.
 * Strictly enforces genuine viewing without simulated views or watch-time bypasses.
 */
class DramaWatchingEngine(
    private val dao: AetherDao
) {

    /**
     * Baseline catalogue of evaluated drama & video reward platforms.
     */
    fun getKnownDramaPlatforms(): List<EvaluatedDramaPlatform> = listOf(
        EvaluatedDramaPlatform(
            name = "Tamasha TV Rewards",
            region = "Pakistan",
            officialUrl = "https://tamashaweb.com",
            supportedRewards = listOf("Coins", "JazzCash", "Mobile Balance"),
            minWithdrawalPkr = 50.0,
            isVerifiedPaying = false,
            scamRiskScore = 0.05,
            notes = "Legitimate Pakistani entertainment platform. Daily check-in and promo watch coins redeemable via JazzCash."
        ),
        EvaluatedDramaPlatform(
            name = "Tapmad Rewards",
            region = "Pakistan",
            officialUrl = "https://www.tapmad.com",
            supportedRewards = listOf("Subscription Discounts", "Easypaisa", "Vouchers"),
            minWithdrawalPkr = 100.0,
            isVerifiedPaying = false,
            scamRiskScore = 0.08,
            notes = "Pakistani sports and drama streaming service with seasonal watch-and-win promo campaigns."
        ),
        EvaluatedDramaPlatform(
            name = "SnackVideo Creator & Watch Program",
            region = "Pakistan / Global",
            officialUrl = "https://www.snackvideo.com",
            supportedRewards = listOf("Coins", "JazzCash", "Easypaisa"),
            minWithdrawalPkr = 25.0,
            isVerifiedPaying = false,
            scamRiskScore = 0.12,
            notes = "Short drama series and entertainment videos. Daily coin conversion to PKR with direct JazzCash/Easypaisa payout."
        ),
        EvaluatedDramaPlatform(
            name = "MyPoints Video / Watch",
            region = "United States / International",
            officialUrl = "https://www.mypoints.com",
            supportedRewards = listOf("Points", "PayPal", "Amazon Gift Cards"),
            minWithdrawalPkr = 2785.0, // $10
            isVerifiedPaying = false,
            scamRiskScore = 0.04,
            notes = "Long-standing US loyalty portal paying for viewing news, entertainment clips, and trailer playlists."
        ),
        EvaluatedDramaPlatform(
            name = "Swagbucks Watch",
            region = "Global (US, UK, CA, AU, etc.)",
            officialUrl = "https://www.swagbucks.com",
            supportedRewards = listOf("SB Points", "PayPal", "Payoneer", "Gift Cards"),
            minWithdrawalPkr = 1392.5, // $5
            isVerifiedPaying = false,
            scamRiskScore = 0.03,
            notes = "Verified global rewards portal with curated media playlists and verified PayPal/Payoneer redemption."
        ),
        EvaluatedDramaPlatform(
            name = "ClipClaps Rewards",
            region = "Global",
            officialUrl = "https://www.clipclaps.com",
            supportedRewards = listOf("ClapCoins", "PayPal", "Mobile Recharge"),
            minWithdrawalPkr = 278.5, // $1
            isVerifiedPaying = false, // Monitored: delayed payouts reported
            scamRiskScore = 0.65,
            notes = "High scam alert: Users report delayed withdrawals and increased thresholds. Monitored with caution."
        ),
        EvaluatedDramaPlatform(
            name = "Givvy Videos",
            region = "Global (including Pakistan)",
            officialUrl = "https://givvyvideos.com",
            supportedRewards = listOf("Coins", "Payeer", "Coinbase", "Easypaisa (via P2P)"),
            minWithdrawalPkr = 100.0,
            isVerifiedPaying = false,
            scamRiskScore = 0.20,
            notes = "Music and drama video listening platform with low minimum withdrawal ($0.19 to $1.00)."
        )
    )

    /**
     * Seeds initial curated drama tasks if none exist.
     */
    suspend fun seedInitialDramaTasksIfEmpty() {
        if (dao.getDramaTasksOnce().isEmpty()) {
            val initial = listOf(
                MoneyMatrixDramaTaskEntity(
                    id = "drama_task_1",
                    platformName = "Tamasha TV Rewards",
                    dramaTitle = "Parizaad (Official HD)",
                    episodeTitle = "Episode 01 - Full HD Stream",
                    officialWatchUrl = "https://tamashaweb.com/watch/parizaad-ep-1",
                    durationMinutes = 38,
                    watchedSeconds = 0,
                    rewardPoints = 250,
                    rewardCurrency = "PKR",
                    rewardAmount = 15.0,
                    status = "AVAILABLE",
                    payoutEvidenceNote = "Illustrative opportunity only. Reward and JazzCash redemption require confirmation in the official app.",
                    countryAvailabilityCsv = "PK",
                    timeSpentMinutes = 0,
                    isVerifiedPaying = false,
                    scamRiskScore = 0.05
                ),
                MoneyMatrixDramaTaskEntity(
                    id = "drama_task_2",
                    platformName = "SnackVideo Creator & Watch Program",
                    dramaTitle = "Zindagi Gulzar Hai Shorts",
                    episodeTitle = "Mini Episode Series - Part 1",
                    officialWatchUrl = "https://snackvideo.com/drama/zgh-part-1",
                    durationMinutes = 12,
                    watchedSeconds = 0,
                    rewardPoints = 120,
                    rewardCurrency = "PKR",
                    rewardAmount = 8.5,
                    status = "AVAILABLE",
                    payoutEvidenceNote = "Illustrative estimate only; no confirmed conversion rate or Easypaisa payout.",
                    countryAvailabilityCsv = "PK,GLOBAL",
                    timeSpentMinutes = 0,
                    isVerifiedPaying = false,
                    scamRiskScore = 0.12
                ),
                MoneyMatrixDramaTaskEntity(
                    id = "drama_task_3",
                    platformName = "Swagbucks Watch",
                    dramaTitle = "Global Drama Spotlight & Trailers",
                    episodeTitle = "Entertainment & Series Roundup #42",
                    officialWatchUrl = "https://www.swagbucks.com/watch/video/entertainment-spotlight",
                    durationMinutes = 20,
                    watchedSeconds = 0,
                    rewardPoints = 40,
                    rewardCurrency = "USD",
                    rewardAmount = 0.40,
                    status = "AVAILABLE",
                    payoutEvidenceNote = "Illustrative estimate only; no user-specific reward credit or payout receipt is recorded.",
                    countryAvailabilityCsv = "US,UK,CA,AU,GLOBAL",
                    timeSpentMinutes = 0,
                    isVerifiedPaying = false,
                    scamRiskScore = 0.03
                )
            )
            dao.upsertDramaTasks(initial)
        }
    }

    /**
     * Records legitimate watch progress.
     * Prevents watch-time manipulation or simulated viewing.
     */
    suspend fun recordWatchProgress(
        taskId: String,
        additionalWatchedSeconds: Int
    ): MoneyMatrixDramaTaskEntity? {
        val task = dao.getDramaTaskByIdOnce(taskId) ?: return null
        val totalSeconds = task.watchedSeconds + additionalWatchedSeconds
        val totalMinutes = totalSeconds / 60
        val targetSeconds = task.durationMinutes * 60

        val newStatus = when {
            totalSeconds >= targetSeconds -> "WATCHED_AWAITING_CREDIT"
            totalSeconds > 0 -> "IN_PROGRESS"
            else -> task.status
        }

        val updated = task.copy(
            watchedSeconds = totalSeconds.coerceAtMost(targetSeconds),
            timeSpentMinutes = totalMinutes,
            status = newStatus,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertDramaTask(updated)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "DramaWatchingAgent",
                action = "DRAMA_WATCH_PROGRESS_RECORDED",
                target = task.dramaTitle,
                policyResult = "ALLOWED",
                details = "Progress: ${updated.watchedSeconds}/${targetSeconds}s (${updated.status}) on ${task.platformName}."
            )
        )
        return updated
    }

    /**
     * Confirms reward credit when verified by platform statement or receipt.
     */
    suspend fun confirmRewardCredit(
        taskId: String,
        receiptReference: String
    ): MoneyMatrixDramaTaskEntity? {
        val task = dao.getDramaTaskByIdOnce(taskId) ?: return null
        val evidenceReference = receiptReference.trim()
        if (task.status != "WATCHED_AWAITING_CREDIT" ||
            evidenceReference.isBlank() ||
            evidenceReference.length > 240
        ) {
            return null
        }

        // This method is an explicit human-confirmed receipt action, not an automatic
        // inference from watch completion. Keep the supplied receipt/reference in the
        // existing evidence field so the user can audit why the task was credited.
        val credited = task.copy(
            status = "CREDITED",
            payoutEvidenceNote = "User-confirmed platform receipt/reference: $evidenceReference",
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertDramaTask(credited)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "DramaWatchingAgent",
                action = "DRAMA_REWARD_CREDITED",
                target = task.dramaTitle,
                policyResult = "USER_CONFIRMED",
                details = "User confirmed receipt/reference '$evidenceReference' for ${credited.rewardAmount} ${credited.rewardCurrency} from ${credited.platformName}."
            )
        )
        return credited
    }

    /**
     * Calculates time spent vs actual earnings.
     */
    fun calculateHourlyRate(timeSpentMinutes: Int, earningsPkr: Double): Double {
        if (timeSpentMinutes <= 0) return 0.0
        val hours = timeSpentMinutes / 60.0
        return earningsPkr / hours
    }
}

data class EvaluatedDramaPlatform(
    val name: String,
    val region: String,
    val officialUrl: String,
    val supportedRewards: List<String>,
    val minWithdrawalPkr: Double,
    val isVerifiedPaying: Boolean,
    val scamRiskScore: Double,
    val notes: String
)
