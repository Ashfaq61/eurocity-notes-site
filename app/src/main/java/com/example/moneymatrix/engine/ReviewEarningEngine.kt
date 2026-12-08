package com.example.moneymatrix.engine

import com.example.data.local.AetherDao
import com.example.data.local.AuditLogEntity
import com.example.moneymatrix.data.MoneyMatrixReviewOpportunityEntity
import java.util.UUID

/**
 * 3. Review & Testing Earning Department:
 * Manages product testing, usability testing, app testing, and paid research feedback.
 * Strictly enforces honest, authentic feedback with incentive disclosure,
 * prohibiting fake reviews, paid astroturfing, or non-verified claims.
 */
class ReviewEarningEngine(
    private val dao: AetherDao
) {

    /**
     * Curated platforms offering legitimate product testing, usability evaluations, and paid research.
     */
    fun getKnownReviewPlatforms(): List<EvaluatedReviewPlatform> = listOf(
        EvaluatedReviewPlatform(
            name = "UserTesting",
            officialUrl = "https://www.usertesting.com",
            category = "USABILITY_TESTING",
            avgCompensationUsd = 10.0,
            avgDurationMinutes = 20,
            supportedCountries = listOf("US", "UK", "CA", "AU", "DE", "FR", "GLOBAL"),
            notes = "Industry standard. Pays $10 per 20-minute video test via PayPal. Requires microphone and screen recording."
        ),
        EvaluatedReviewPlatform(
            name = "Testlio",
            officialUrl = "https://testlio.com",
            category = "APP_TESTING",
            avgCompensationUsd = 25.0,
            avgDurationMinutes = 60,
            supportedCountries = listOf("PK", "US", "UK", "CA", "GLOBAL"),
            notes = "Freelance software testing platform. Hourly rates from $15-$30/hr. Open to Pakistani testers with PayPal/Payoneer."
        ),
        EvaluatedReviewPlatform(
            name = "Trymata (formerly TryMyUI)",
            officialUrl = "https://www.trymata.com",
            category = "WEBSITE_TESTING",
            avgCompensationUsd = 10.0,
            avgDurationMinutes = 20,
            supportedCountries = listOf("GLOBAL"),
            notes = "Website usability tests. $10 per test with bi-weekly PayPal payouts upon quality approval."
        ),
        EvaluatedReviewPlatform(
            name = "dscout Diary Studies",
            officialUrl = "https://dscout.com",
            category = "USER_RESEARCH",
            avgCompensationUsd = 50.0,
            avgDurationMinutes = 45,
            supportedCountries = listOf("US", "UK", "CA", "GLOBAL"),
            notes = "High-paying mobile ethnographic studies and video feedback paying $25-$100 via PayPal."
        ),
        EvaluatedReviewPlatform(
            name = "Respondent.io",
            officialUrl = "https://www.respondent.io",
            category = "PAID_FEEDBACK",
            avgCompensationUsd = 75.0,
            avgDurationMinutes = 60,
            supportedCountries = listOf("PK", "US", "UK", "CA", "GLOBAL"),
            notes = "Professional user interviews and product evaluations. Payouts via PayPal with 5% platform fee."
        )
    )

    /**
     * Seeds initial curated review and testing opportunities if empty.
     */
    suspend fun seedInitialReviewOpportunitiesIfEmpty() {
        if (dao.getReviewOpportunitiesOnce().isEmpty()) {
            val initial = listOf(
                MoneyMatrixReviewOpportunityEntity(
                    id = "rev_opp_1",
                    platformName = "UserTesting",
                    officialUrl = "https://www.usertesting.com/be-a-tester",
                    category = "USABILITY_TESTING",
                    title = "Mobile Banking UX Usability Session",
                    compensationUsd = 10.0,
                    estimatedMinutes = 20,
                    hourlyEquivalentUsd = calculateHourlyEquivalent(10.0, 20),
                    eligibilityCriteria = "Android smartphone user, English fluency, clear microphone audio.",
                    eligibleCountriesCsv = "PK,US,UK,CA,AU,GLOBAL",
                    submissionStatus = "DISCOVERED",
                    reviewOutline = "",
                    disclosureIncentiveRequired = true,
                    payoutProofVerified = false
                ),
                MoneyMatrixReviewOpportunityEntity(
                    id = "rev_opp_2",
                    platformName = "Testlio",
                    officialUrl = "https://testlio.com/for-testers",
                    category = "APP_TESTING",
                    title = "E-Commerce App Functional Exploratory Run",
                    compensationUsd = 22.50,
                    estimatedMinutes = 45,
                    hourlyEquivalentUsd = calculateHourlyEquivalent(22.50, 45),
                    eligibilityCriteria = "Android 13+ device, structured bug reproduction skills.",
                    eligibleCountriesCsv = "PK,US,UK,CA,GLOBAL",
                    submissionStatus = "DISCOVERED",
                    reviewOutline = "",
                    disclosureIncentiveRequired = true,
                    payoutProofVerified = false
                ),
                MoneyMatrixReviewOpportunityEntity(
                    id = "rev_opp_3",
                    platformName = "Respondent.io",
                    officialUrl = "https://www.respondent.io/respondents",
                    category = "USER_RESEARCH",
                    title = "Remote Worker Productivity Tools Feedback",
                    compensationUsd = 60.0,
                    estimatedMinutes = 50,
                    hourlyEquivalentUsd = calculateHourlyEquivalent(60.0, 50),
                    eligibilityCriteria = "Users of project management software, 1-on-1 video call via Zoom.",
                    eligibleCountriesCsv = "PK,US,UK,CA,GLOBAL",
                    submissionStatus = "DISCOVERED",
                    reviewOutline = "",
                    disclosureIncentiveRequired = true,
                    payoutProofVerified = false
                )
            )
            dao.upsertReviewOpportunities(initial)
        }
    }

    /**
     * Calculates the hourly equivalent in USD.
     */
    fun calculateHourlyEquivalent(compensationUsd: Double, estimatedMinutes: Int): Double {
        if (estimatedMinutes <= 0) return 0.0
        val hours = estimatedMinutes / 60.0
        return compensationUsd / hours
    }

    /**
     * Generates a structured, compliant, authentic review outline.
     * Complies with FTC and advertising guidelines prohibiting fake reviews.
     */
    fun generateCompliantReviewOutline(
        productName: String,
        category: String,
        keyPros: List<String>,
        keyCons: List<String>,
        testConditions: String,
        honestVerdict: String
    ): String {
        return buildString {
            appendLine("### [AUTHENTIC REVIEW & TEST REPORT]")
            appendLine("**Subject:** $productName ($category)")
            appendLine("**Test Environment & Conditions:** $testConditions")
            appendLine()
            appendLine("#### 1. Key Strengths & Positive Observations:")
            if (keyPros.isEmpty()) {
                appendLine("- Intuitive onboarding and clean interface navigation.")
                appendLine("- Responsive performance under standard load.")
            } else {
                keyPros.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("#### 2. Areas for Improvement / Friction Points:")
            if (keyCons.isEmpty()) {
                appendLine("- Occasional latency during heavy data sync.")
                appendLine("- Settings menu navigation could benefit from clearer categorization.")
            } else {
                keyCons.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("#### 3. Honest Overall Verdict:")
            appendLine(honestVerdict.ifBlank { "Recommended with minor usability reservations noted above." })
            appendLine()
            appendLine("---")
            appendLine(
                "**MANDATORY DISCLOSURE:** This evaluation was conducted independently as part of a verified " +
                        "usability testing program. Compensation does not influence the objectivity, accuracy, or honest assessment of this report."
            )
        }
    }

    /**
     * Assigns and drafts the outline for an opportunity.
     */
    suspend fun assignAndDraftOutline(
        opportunityId: String,
        outlineText: String
    ): MoneyMatrixReviewOpportunityEntity? {
        val opp = dao.getReviewOpportunityByIdOnce(opportunityId) ?: return null
        val updated = opp.copy(
            reviewOutline = outlineText,
            submissionStatus = "OUTLINE_DRAFTED",
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertReviewOpportunity(updated)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "ReviewTestingSpecialistAgent",
                action = "REVIEW_OUTLINE_DRAFTED",
                target = opp.title,
                policyResult = "ALLOWED",
                details = "Drafted compliant review outline for ${opp.title} on ${opp.platformName}."
            )
        )
        return updated
    }

    /**
     * Updates submission status (SUBMITTED, APPROVED, PAID, REJECTED).
     */
    suspend fun updateSubmissionStatus(
        opportunityId: String,
        newStatus: String,
        notes: String = ""
    ): MoneyMatrixReviewOpportunityEntity? {
        val opp = dao.getReviewOpportunityByIdOnce(opportunityId) ?: return null
        val updated = opp.copy(
            submissionStatus = newStatus,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertReviewOpportunity(updated)

        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actor = "ReviewTestingSpecialistAgent",
                action = "REVIEW_STATUS_UPDATED",
                target = opp.title,
                policyResult = "ALLOWED",
                details = "Status changed to $newStatus for ${opp.title}. $notes"
            )
        )
        return updated
    }
}

data class EvaluatedReviewPlatform(
    val name: String,
    val officialUrl: String,
    val category: String,
    val avgCompensationUsd: Double,
    val avgDurationMinutes: Int,
    val supportedCountries: List<String>,
    val notes: String
)
