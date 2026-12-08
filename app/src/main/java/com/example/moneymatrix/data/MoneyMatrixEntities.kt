package com.example.moneymatrix.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 1. Drama Watching Tasks:
 * Tracks legitimate entertainment and drama reward platforms (Pakistani & International),
 * episodes, progress, coins/currency conversion, and payout verification without simulated views.
 */
@Entity(tableName = "mm_drama_tasks")
data class MoneyMatrixDramaTaskEntity(
    @PrimaryKey val id: String,
    val platformName: String,
    val dramaTitle: String,
    val episodeTitle: String,
    val officialWatchUrl: String,
    val durationMinutes: Int,
    val watchedSeconds: Int = 0,
    val rewardPoints: Int,
    val rewardCurrency: String = "PKR",
    val rewardAmount: Double,
    val status: String, // AVAILABLE, IN_PROGRESS, WATCHED_AWAITING_CREDIT, CREDITED, FAILED
    val payoutEvidenceNote: String = "",
    val countryAvailabilityCsv: String = "PK,US,UK,GLOBAL",
    val timeSpentMinutes: Int = 0,
    val isVerifiedPaying: Boolean = false,
    val scamRiskScore: Double = 0.05, // 0.0 to 1.0 (lower is safer)
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 2. Ads Watching Tasks:
 * Tracks legitimate advertising rewards, rewarded video, and offerwall programs,
 * calculating earnings per minute and monitoring daily limits and payment health.
 */
@Entity(tableName = "mm_ad_tasks")
data class MoneyMatrixAdTaskEntity(
    @PrimaryKey val id: String,
    val platformName: String,
    val officialUrl: String,
    val adFormat: String, // REWARDED_VIDEO, OFFERWALL, INTERSTITIAL, PTC
    val rewardAmountUsd: Double,
    val viewingTimeSeconds: Int,
    val earningsPerMinuteUsd: Double,
    val dailyLimitCount: Int = 20,
    val dailyCompletedCount: Int = 0,
    val status: String, // AVAILABLE, COMPLETED, PENDING_APPROVAL, CREDITED, LIMIT_REACHED
    val platformPayingStatus: String = "UNVERIFIED", // PAYING, DELAYED, STOPPED_PAYING_SCAM
    val lastCreditedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 3. Review Earning Opportunities:
 * Manages product testing, usability evaluations, paid research feedback,
 * survey panels, and beta programs with strict anti-fake disclosure compliance.
 */
@Entity(tableName = "mm_review_opportunities")
data class MoneyMatrixReviewOpportunityEntity(
    @PrimaryKey val id: String,
    val platformName: String,
    val officialUrl: String,
    val category: String, // PRODUCT_TESTING, PAID_FEEDBACK, APP_TESTING, USABILITY_TESTING, USER_RESEARCH, BETA_PROGRAM
    val title: String,
    val compensationUsd: Double,
    val estimatedMinutes: Int,
    val hourlyEquivalentUsd: Double,
    val eligibilityCriteria: String,
    val eligibleCountriesCsv: String = "PK,US,UK,CA,AU,DE,FR,AE,SA",
    val submissionStatus: String, // DISCOVERED, ASSIGNED, OUTLINE_DRAFTED, SUBMITTED, APPROVED, PAID, REJECTED
    val reviewOutline: String = "",
    val disclosureIncentiveRequired: Boolean = true,
    val payoutProofVerified: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 4. Global Earning Platform Discovery:
 * Stores evaluated global platforms across all 16 earning categories
 * with all 12 metadata attributes required by Money Matrix.
 */
@Entity(tableName = "mm_global_platforms")
data class MoneyMatrixGlobalPlatformEntity(
    @PrimaryKey val id: String,
    val name: String,
    val officialWebsite: String,
    val category: String, // DRAMA_WATCHING, VIDEO_WATCHING, ADS_WATCHING, PAID_SURVEYS, PRODUCT_TESTING, APP_TESTING, WEBSITE_TESTING, PAID_REVIEWS, MICROTASKS, FREELANCING, AFFILIATE_MARKETING, DIGITAL_PRODUCTS, AI_SERVICES, CONTENT_CREATION, REMOTE_JOBS, REFERRAL_PROGRAMS
    val countryAvailabilityCsv: String,
    val registrationRequirements: String,
    val ageRequirements: String,
    val earningMethod: String,
    val minWithdrawalUsd: Double,
    val paymentMethodsCsv: String, // JAZZCASH, EASYPAISA, PAKISTAN_BANK, PAYPAL, PAYONEER, WISE, GIFT_CARDS, CRYPTO
    val actualPayoutEvidence: String,
    val userReviewsAndComplaints: String,
    val termsAndConditionsSummary: String,
    val apiAvailability: String, // NONE, REST_API, WEBHOOK, RSS_FEED, OFFICIAL_SDK
    val riskAndScamScore: Double, // 0 to 100% (higher means more legitimate)
    val legitimacyStatus: String, // GENUINE_VERIFIED, UNDER_MONITORING, SCAM_ALERT, STOPPED_PAYING
    val acceptsPakistan: Boolean,
    val lastDiscoveredAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 7. Autonomous Account Management:
 * Securely manages multiple legitimate accounts using real identity,
 * tracking verification states and session credentials without prohibited spoofing.
 */
@Entity(tableName = "mm_accounts")
data class MoneyMatrixAccountEntity(
    @PrimaryKey val id: String,
    val platformId: String,
    val platformName: String,
    val accountEmail: String,
    val maskedUsername: String,
    val credentialSecretAlias: String,
    val registrationStatus: String, // OPPORTUNITY_DISCOVERED, REGISTRATION_ASSISTED, PROFILE_COMPLETED, AWAITING_VERIFICATION, ACTIVE_VERIFIED, RESTRICTED, SUSPENDED
    val verificationLevel: String, // UNVERIFIED, EMAIL_VERIFIED, PHONE_VERIFIED, KYC_VERIFIED
    val genuineCountry: String = "Pakistan",
    val accountRestrictionsNote: String = "",
    val lastSessionActiveAt: Long = System.currentTimeMillis(),
    val requiresUserApprovalForTx: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 5 & 11. Autonomous CEO Reports & Profit Intelligence Ledger:
 * Stores comprehensive daily, weekly, and monthly performance snapshots
 * with executive summaries, net earnings, effort-per-hour, and scam alerts.
 */
@Entity(tableName = "mm_reports")
data class MoneyMatrixReportEntity(
    @PrimaryKey val id: String,
    val reportType: String, // DAILY, WEEKLY, MONTHLY
    val title: String,
    val periodStart: Long,
    val periodEnd: Long,
    val totalGrossUsd: Double,
    val totalNetUsd: Double,
    val totalPkr: Double,
    val hoursSpent: Double,
    val hourlyAverageUsd: Double,
    val tasksCompletedCount: Int,
    val topPerformingPlatformsCsv: String,
    val scamsDetectedCount: Int,
    val executiveSummary: String,
    val createdAt: Long = System.currentTimeMillis()
)
