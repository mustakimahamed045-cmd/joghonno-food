# Joghonnno Food SMS Automation

This branch contains an isolated SMS automation implementation. It is not deployed to the live website.

## Components

- Android app: SIM selection, WorkManager queue polling, multipart SMS send and send-result acknowledgement.
- Cloudflare Worker changes: authenticated admin APIs, one-time device token registration, SMS templates, order-event queue, campaign queue and history.
- Admin page: `/sms-admin` (available only after the Worker changes and static asset are deployed).

## Important deployment boundary

Do not deploy this branch to the production Worker until the preview build and end-to-end tests pass. The existing production Worker and D1 database have not been changed by these commits. The new tables are created lazily by `ensureSmsSchema` when the new code is deployed and its SMS endpoints are called.

Before production:
1. Deploy the branch to an isolated preview Worker with an isolated preview D1 database.
2. Test a new web order, moderator/admin manual order, Confirmed, Preparing, Ready, Out for Delivery and Delivered transitions.
3. Test SIM 1 and SIM 2, send callbacks, retry, stale queue recovery, duplicate prevention and campaign recipient selection.
4. Confirm the exact production D1 binding. Do not rely on the current Wrangler preview/production binding names without verifying their IDs.
5. Back up the production D1 database and deploy only after explicit approval.

## Admin setup after preview deployment

1. Sign in to the existing Admin Panel.
2. Open `/sms-admin`.
3. In Android Gateway, generate a device token and copy it once.
4. Install the APK, enter the HTTPS API URL, token, choose SIM 1 or SIM 2, grant SMS permission, save and start automation.
5. Edit order templates in Templates.
6. Record explicit marketing consent in Customers & Consent before including a number in an offer campaign.
7. Create a campaign in Offer Campaign. It queues SMS for opted-in numbers only.

## Template variables

- `{customer_name}`
- `{order_id}`
- `{total_amount}`
- `{delivery_charge}`
- `{website}`

## Android limitations

- WorkManager periodic work has a 15-minute minimum interval and Android may defer it further due to Doze, battery optimization, connectivity or vendor restrictions. A one-time poll is scheduled when the user starts automation.
- The phone must remain powered on, have mobile service and internet, and retain the SMS permission.
- Android may hard-restrict `SEND_SMS` for sideloaded apps; a normal runtime permission dialog may not be sufficient on every device.
- SMS send callback confirms Android/carrier submission status, not guaranteed handset delivery/read receipt.
- The current implementation uses a single selected SIM subscription ID.

## Marketing safety

Promotional messages are queued only for numbers explicitly marked as opted in. Existing order history is not treated as marketing consent. Provide an opt-out path and remove opted-out numbers before campaigns.
