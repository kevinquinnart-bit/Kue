// v2026.12.30
package art.kquinn.kuemoney

/**
 * Where some banks keep the two things KueMoney needs: a notification for every payment, and a file of what came
 * before.
 */
object BankSteps {
    /** How to get [file], and the [site] it is got from when the app doesn't give it. */
    class Steps(val notify: String = "", val file: String = "", val site: String = "")

    private val known =
        mapOf(
            "Barclays" to
                Steps(
                    notify =
                        "In the Barclays app: More, Settings, Push notifications, then turn on payment alerts. " +
                            "It then notifies you of each card payment and of money coming in."
                ),
            "PayPal" to
                Steps(
                    file =
                        "1. On PayPal's website, not in its app, open Activity and tap Download.\n" +
                            "2. Tap See more reports, then Activity report.\n" +
                            "3. Choose Balance affecting and CSV, make the report and download it.\n" +
                            "4. Pick it here.",
                    site = "https://www.paypal.com",
                ),
            "Curve" to
                Steps(
                    file =
                        "1. In Curve, open the Timeline and tap the share icon at the top.\n" +
                            "2. Curve emails you a CSV file. Save it on this phone.\n" +
                            "3. Pick it here."
                ),
        )

    fun of(bank: String): Steps? = known[bank]
}
