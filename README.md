<!-- v2026.12.31.2 -->
# KueMoney

The Kue family's money app for Android.

- **Budget** (the front page): a complete list of both sides, like a household income and expenditure sheet. Sections
  (Money in, Housing and debts, Utilities, Household, Transport, Insurance and protection, Children and education,
  Health, Social and leisure, Subscriptions, Savings and other), each with the usual items one tap away and room for
  anything else. A column for each person or property, and what's left (or short) each month. Payments and the
  monthly payments of cards and loans appear by themselves. "Keep it up to date" offers changes from real life: lines
  compared with spending, wages and bills that follow the bank, money in or charges not in the budget yet, and lines
  not checked for six months. Then ways to save.
- **Looking ahead** (from the front page): what is safe to spend each day until payday, with everything due before it
  and this month's share of each pot taken off; the bank balance day by day for three months, with its lowest day; Can I
  afford it?, answered with a day; a calendar of what is due; pots, and what rounding up would have saved; everything
  owned less everything owed, month by month; money between friends, bills split and a reminder to send; and the
  person's own inflation: what the same things cost now and a year ago, from their own spending.
- **Payments**: subscriptions, bills, insurance and loans, with reminders. Charges that repeat in your spending and
  aren't payments yet are found and offered (the forgotten subscriptions).
- **Spending**: a Starling account can be linked straight to the bank, with a read-only token its owner makes, and
  brings three years of payments. For the others, the bank apps on the phone are found by themselves, and each payment
  goes in as its bank's app notifies of it. What came before is brought in from a statement: PDF, CSV, OFX or QIF,
  shared straight from the bank's app or picked on the phone, and checked against the balances printed on it. PayPal's
  and Curve's own lists are read too, and a payment that one of them and the bank both tell of counts once, with the
  shop's name. The banks are listed by country (23 so far, the phone's own to start with); any other app can be chosen.
  By category and by day; categories learned per shop.
- **Credit**: scores as read from Experian, ClearScore or Credit Karma, with history; cards and loans with interest,
  limit used and time to clear; the quickest way out of all of it, with the interest saved; links to free eligibility checks and free debt advice. KueMoney isn't a lender or
  broker and is paid nothing for links.
- **Joint budget** (in Settings): lines and payments marked Shared, or with a partner's name, kept in step with the
  partner's phone, which opens them as a web page. Spending, cards, loans and scores are never part of it.
- **Deals**: discount code searches for the shops you use most, and a price watch checked daily, with a notice when
  a price drops. Share a product page to KueMoney to watch it.

Security: an optional lock (fingerprint, face or the phone's PIN); everything kept on the phone, sealed with
AES-256-GCM under a key in the phone's Keystore; an optional block on screenshots and Recent apps; a backup file
locked with a password of your own. No account and no bank login; a linked Starling account is asked by the phone
itself. Notifications and statements are read on the phone, by the app and by Android itself, and only if they are
allowed or picked. It goes online only to check for a newer KueMoney, to fetch watched product pages and, when a joint
budget is shared, to keep it in an online store, locked on the phone with a password before it is sent.

Every push to the `kuemoney` branch builds the app and publishes it as `KueMoney.apk` on the `kuemoney` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuemoney/KueMoney.apk
