# SevenDays gift checkout (sandbox only)

STOP opens the browser without changing the existing local countdown. Choose a phone contact in Android Chrome (or enter the number or an email), approve $0.99 using the official PayPal JavaScript SDK, then choose **Send Gift & charge $0.99**. PayPal or Venmo is offered only when the SDK reports it eligible. Approval never charges. Send Gift opens the addressed composer and requests capture of the same order. The user still taps Send in Messages or Mail, and Android does not provide a delivery receipt to checkout. The button makes clear that opening the composer triggers capture; do not enable real billing if actual transmission is a requirement.

The server uses PayPal sandbox exclusively. It verifies the approved order and completed USD capture server-side, uses idempotency keys, and records state in SQLite. The receiver link stays inactive until completion. The app’s clock stops only once it observes the completed capture for that active clock. The sandbox gift page supports one redemption; this does not yet gate a recipient’s Android installation or verify control of their phone number or mailbox. The sender chooses one recipient before approval; the sandbox claim itself is a bearer link.

## Run

Use Node 24 and PayPal **sandbox** app credentials. Keep the secret out of the repository.

```sh
node --test gift-server/server.test.mjs

export PAYPAL_SANDBOX_CLIENT_ID=...
export PAYPAL_SANDBOX_CLIENT_SECRET=...
export GIFT_ORIGIN=http://localhost:8080
export GIFT_DB=/path/outside/the/repo/seven-days-gifts.sqlite
node gift-server/server.mjs
```

For the Android debug app, host the sandbox server at an HTTPS origin, then set `SEVENDAYS_GIFT_ORIGIN` to that origin before building (or use the identically named GitHub Actions repository variable). Without it, STOP reports that checkout is not connected; it never fakes a payment. The release APK has no configured origin.

A real sandbox run requires a configured HTTPS host and sandbox accounts. Live payment and recipient app activation are separate, unshipped work. Don’t put real contact details into sandbox tests.
