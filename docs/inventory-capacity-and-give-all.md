# Inventory capacity and complete give-all catalog

Inventory category capacity and stored-item stack limits default to Integer.MAX_VALUE (2,147,483,647), the maximum count supported by the server/client integer fields. Existing explicit category configuration remains effective. stackableItems=0 retains native resource stack limits; a positive value raises storage admission limits. Native stackLimit stays intact for item semantics, including reusable tools.

The 7.2 StoreWeightLimitNotify category fields are 1, 4, 5, 7, 9 and 14. Their category names remain unresolved, so the packet advertises the shared overall cap in those native fields while each server tab enforces its configured limit. Obsolete placeholder fields are removed and Java is regenerated with protoc 4.36.2.

The existing /give all path enumerates loaded resource definitions rather than legacy numeric ranges and exclusion lists. It includes artifacts, furniture, TPS weapons and the separate Beyond catalog. Ordinary Beyond materials/currencies are granted only once. Owned TPS weapons and avatar cards already handled by avatar granting are not reapplied. Equipment keeps the existing maximum of five copies per type, artifacts respect their native level range, and direct-use unlocks are applied once. Unsupported virtual effects can still be rejected by their existing delivery handler; failures are counted using long arithmetic and logged with reason totals and sample IDs.

Command names, syntax, output string literals and language files are unchanged. Item-use handlers and constellation effects are outside this change.

Tests cover admission at native single-count material limits, repeated 9999 grants, client capacity fields, catalog coverage, artifact levels, ownership deduplication and count-overflow protection. They do not mass-grant items to a live player.
