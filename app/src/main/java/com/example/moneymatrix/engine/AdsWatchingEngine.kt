package com.example.moneymatrix.engine

import com.example.data.local.AetherDao
import com.example.data.local.AuditLogEntity
import com.example.moneymatrix.data.MoneyMatrixAdTaskEntity
import java.util.UUID

/**
 * 2. Ads Watching Earning Engine:
 * Evaluates rewarded video, offerwalls, and pay-to-click networks.
 * Calculates earnings per minute, enforces daily frequency caps,
 * and detects non-paying or deadbeat scam ad platforms.
 */
class AdsWatchingEngine(
    private val dao: AetherDao
) {

    /**
     * Known evaluated advertising reward networks.
     */
    fun getKnownAdNetworks(): List<EvaluatedAdNetwork> = listOf(
        EvaluatedAdNetwork(
            name = "Freecash Offerwall & Rewarded Video",
            officialUrl = "https://freecash.com",
            adFormat = "REWARDED_VIDEO",
            avgEarningsPerMinuteUsd = 0.035,
            dailyLimitCount = 30,
            payingStatus = "UNVERIFIED",
            supportedWithdrawals = listOf("PayPal", "Crypto", "Visa", "Gift Cards"),
            notes = "Top-tier verified offerwall. Fast payouts with $0.50 minimum for crypto or $5 for PayPal."
        ),
        EvaluatedAdNetwork(
            name = "Timebucks Rewarded Ads & Slides",
            officialUrl = "https://timebucks.com",
            adFormat = "PTC",
            avgEarningsPerMinuteUsd = 0.015,
            dailyLimitCount = 25,
            payingStatus = "UNVERIFIED",
            supportedWithdrawals = listOf("Payeer", "AirTM", "Litecoin"),
            notes = "Legitimate microtask & ad click site with weekly payments. Supports Pakistan directly via Payeer/AirTM."
        ),
        EvaluatedAdNetwork(
            name = "Cointiply Rewarded Faucet & Ads",
            officialUrl = "https://cointiply.com",
            adFormat = "REWARDED_VIDEO",
            avgEarningsPerMinuteUsd = 0.020,
            dailyLimitCount = 20,
            payingStatus = "UNVERIFIED",
            supportedWithdrawals = listOf("Bitcoin", "Dodgecoin", "Dash"),
            notes = "Established rewards portal. Reliable crypto payouts with genuine human captcha validation."
        ),
        EvaluatedAdNetwork(
            name = "AdFly Legacy Pay-to-Click",
            officialUrl = "https://adfly.com",
            adFormat = "PTC",
            avgEarningsPerMinuteUsd = 0.002,
            dailyLimitCount = 10,
            payingStatus = "STOPPED_PAYING_SCAM",
            supportedWithdrawals = listOf("PayPal", "Payoneer"),
            notes = "Scam warning: Domain migrated and discontinued payout processing for multiple international accounts."
        ),
        EvaluatedAdNetwork(
            name = "Lootup Rewarded Videos",
            officialUrl = "https://lootup.me",
            adFormat = "OFFERWALL",
            avgEarningsPerMinuteUsd = 0.025,
            dailyLimitCount = 15,
            payingStatus = "UNVERIFIED",
            supportedWithdrawals = listOf("PayPal", "Crypto", "Gift Cards"),
            notes = "Verified offerwall aggregator paying out via PayPal and crypto within 48 hours."
        )
    )

    /**
     * Seeds initial curated ad tasks if table is empty.
     */
    suspend fun seedInitialAdTasksIfEmpty() {
        if (dao.getAdTasksOnce().isEmpty()) {
            val initial = listOf(
                MoneyMatrixAdTaskEntity(
                    id = "ad_task_1",
                    platformName = "Freecash Offerwall & Rewarded Video",
                    officialUrl = "https://freecash.com/rewards/ads",
                    adFormat = "REWARDED_VIDEO",
                    rewardAmountUsd = 0.04,
                    viewingTimeSeconds = 60,
                    earningsPerMinuteUsd = calculateEarningsPerMinute(0.04, 60),
                    dailyLimitCount = 20,
                    dailyCompletedCount = 0,
                    status = "AVAILABLE",
                    platformPayingStatus = "UNVERIFIED"
                ),
                MoneyMatrixAdTaskEntity(
                    id = "ad_task_2",
                    platformName = "Timebucks Rewarded Ads & Slides",
                    officialUrl = "https://timebucks.com/tasks/clicks",
                    adFormat = "PTC",
                    rewardAmountUsd = 0.015,
                    viewingTimeSeconds = 30,
                    earningsPerMinuteUsd = calculateEarningsPerMinute(0.015, 30),
                    dailyLimitCount = 25,
                    dailyCompletedCount = 0,
                    status = "AVAILABLE",
                    platformPayingStatus = "UNVERIFIED"
                ),
                MoneyMatrixAdTaskEntity(
                    id = "ad_task_3",
                    platformName = "Cointiply Rewarded Faucet & Ads",
                    officialUrl = "https://cointiply.com/ptc",
                    adFormat = "REWARDED_VIDEO",
                    rewardAmountUsd = 0.02,
                    viewingTimeSeconds = 45,
                    earningsPerMinuteUsd = calculateEarningsPerMinute(0.02, 45),
                    dailyLimitCount = 15,
                    dailyCompletedCount = 0,
                    status = "AVAILABLE",
                    platformPayingStatus = "UNVERIFIED"
                )
            )
            dao.upsertAdTasks(initial)
        }
    }

    /**
     * Calculates earnings per minute in USD.
     */
    fun calculateEarningsPerMinute(rewardUsd: Double, viewingTimeSeconds: Int): Double {
        if (viewingTimeSeconds <= 0) return 0.0
        val minutes = viewingTimeSeconds / 60.0
        return rewardUsd / minutes
    }

    /**
     * Records completion of an ad viewing task with daily limit validation.
     */
    suspend fun recordAdTaskCompletion(taskId: String): MoneyMatrixAdTaskEntity? {
        val task = dao.getAdTaskByIdOnce(taskId) ?: return null
        if (task.platformPayingStatus == "STOPPED_PAYING_SCAM") {
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actor = "AdsWatchingAgent",
                    action = "AD_TASK_REJECTED_SCAM",
                    target = task.platformName,
                    policyResult = "BLOCKED",
                    details = "Refused to execute ad task: platform is flagged as STOPPED_PAYING_SCAM."
                )
            )
            return null
        }

        val newCompletedCount = task.dailyCompletedCount + 1
        val newStatus = if (newCompletedCount >= task.dailyLimitCount) {
            "LIMIT_REACHED"
        } else {
            "PENDING_APPROVAL"
        }

        // A completed view is not proof that the advertiser credited a reward.
        // Keep the task pending until a real platform statement or receipt is reconciled.
        val activityAt = System.currentTimeMillis()
        val updated = task.copy(
            dailyCompletedCount = newCompletedCount,
            status = newStatus,
            lastCreditedAt = activityAt, // legacy field also anchors the daily activity reset
            updatedAt = activityAt
        )
        dao.upsertAdTask(updated)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "AdsWatchingAgent",
                action = "AD_TASK_COMPLETED",
                target = task.platformName,
                policyResult = "ALLOWED",
                details = "Completed ${task.adFormat} ad on ${task.platformName}. Reward: $${task.rewardAmountUsd} (${updated.dailyCompletedCount}/${task.dailyLimitCount} today)."
            )
        )
        return updated
    }

    /**
     * Updates platform paying health status (e.g. flagging a scam or delayed payouts).
     */
    suspend fun updatePlatformPayingStatus(
        taskId: String,
        newStatus: String,
        reason: String
    ): MoneyMatrixAdTaskEntity? {
        val task = dao.getAdTaskByIdOnce(taskId) ?: return null
        val updated = task.copy(
            platformPayingStatus = newStatus,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertAdTask(updated)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "ScamFraudInvestigatorAgent",
                action = "AD_PLATFORM_STATUS_UPDATED",
                target = task.platformName,
                policyResult = "ALLOWED",
                details = "Updated ${task.platformName} paying status to $newStatus. Reason: $reason"
            )
        )
        return updated
    }
}

data class EvaluatedAdNetwork(
    val name: String,
    val officialUrl: String,
    val adFormat: String,
    val avgEarningsPerMinuteUsd: Double,
    val dailyLimitCount: Int,
    val payingStatus: String,
    val supportedWithdrawals: List<String>,
    val notes: String
)
