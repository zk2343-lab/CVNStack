<!-- AI-assisted. -->

# Equivalence partitions for the waitlist API

Coverage for [issue #48](https://github.com/zk2343-lab/CVNStack/issues/48). Each table names
the test and the representative inputs. Controller tests exercise HTTP with real services and
mocked storage unless the table identifies PostgreSQL/Redis integration. Storage tests assert
adapter outcomes, including the application exception corresponding to an HTTP status. Binding
and routing errors come from Spring MVC. Application errors use the `error` field.

## POST /waitlists

| ID | Input or precondition | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| CR-01 | Name and settings | Valid object, fresh name `Support`, 10 slots, 5 minutes | 200, generated UUID and saved settings | `CreateWaitlistControllerTest#validPostReturns200WithGeneratedIdAndSettings` |
| CR-02 | Name | Invalid business input, omitted with valid settings, null, `""`, `" "`, and empty object `{}` | 400 `INVALID_REQUEST`, no persistence | `CreateWaitlistControllerTest#invalidSettingsReturn400WithoutPersistence` |
| CR-03 | Name already stored | Invalid duplicate name | 409 `CONFLICT` | `CreateWaitlistControllerTest#duplicateNameReturns409` (HTTP mapping), `PostgresWaitlistStorageTest#duplicateNameIsConflictOnInsertAndUpdate` (real uniqueness) |
| CR-04 | Each numeric setting independently | Invalid nonpositive integer, `-1`, `0` | 400 `INVALID_REQUEST` | `CreateWaitlistControllerTest#invalidSettingsReturn400WithoutPersistence`, `WaitlistTest#rejectsNonPositiveCapacity`, `WaitlistTest#rejectsNonPositiveProcessingTime` |
| CR-05 | Each numeric setting independently | Valid positive integer, `1`, `2`, `2147483647` | 200 with exact bound value. No smaller business maximum | `CreateWaitlistControllerTest#numericSettingBinding` |
| CR-06 | Each numeric setting independently | Numeric string `"2"` binds as integer 2 | 200 with value 2 | `CreateWaitlistControllerTest#numericSettingBinding` |
| CR-07 | Each numeric setting independently | Unbindable JSON number `2147483648` (int overflow), `"abc"` (nonnumeric string), `2.5` (fractional number) | Framework 400, no persistence | `CreateWaitlistControllerTest#numericSettingBinding` |
| CR-08 | Valid name and other setting | Omitted setting or explicit JSON null binds to primitive zero | Business validation returns 400 `INVALID_REQUEST` and identifies the setting | `CreateWaitlistControllerTest#numericSettingBinding` |
| CR-09 | Request body | Absent, JSON null, malformed `{` | Framework 400, no persistence | `CreateWaitlistControllerTest#malformedOrMissingBodyReturns400WithoutPersistence` |

## POST /waitlists/{id}/entries

| ID | Input or precondition | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| AD-01 | Entry name | Valid `Alice`; repeated name allowed | 200 for a valid entry, duplicate names receive distinct IDs | `CreateEntryControllerTest#createsEntryWithGeneratedIdAndWaitingInformation`, `CreateEntryServiceTest#duplicateNamesCreateDistinctEntries`, `PostgresWaitlistStorageTest#entryRoundTripUsesDatabaseWriteTimeAndInsertIsNotAnUpsert` |
| AD-02 | Entry name | Invalid omitted (with priority 1), null, empty, whitespace-only, and `{}` | 400 `INVALID_REQUEST`, no storage access | `CreateEntryControllerTest#invalidFieldsReturn400WithoutStorageAccess` |
| AD-03 | Priority | Valid closed interval 1–5, inputs 1, 2, 3, 4, 5 | 200 and exact priority | `CreateEntryControllerTest#createsEntryWithGeneratedIdAndWaitingInformation` |
| AD-04 | Priority | Invalid below or above interval, `-1`, `0`, `6` | 400 `INVALID_REQUEST` | `CreateEntryControllerTest#invalidFieldsReturn400WithoutStorageAccess` |
| AD-05 | Priority | Omitted or explicit null (default 1), numeric string `"4"` (coerces to 4) | 200 with the listed priority | `CreateEntryControllerTest#createsEntryWithGeneratedIdAndWaitingInformation` |
| AD-06 | JSON binding | Invalid body `{`, `null`, absent, `[]`; invalid field type such as priority `"invalid"`, priority `{}`, name `{}` | Framework 400, no storage access | `CreateEntryControllerTest#unreadableBodyReturns400WithoutStorageAccess` |
| AD-07 | JSON binding of priority | Floating-point tokens `4.5`, `5.9`, `4.0`, `4e0` | Framework 400, no storage access | `CreateEntryControllerTest#floatingPointPriorityReturns400BeforePersistence` |
| AD-08 | Parent ID | Valid existing UUID versus well-formed missing UUID | 200 versus 404 `NOT_FOUND` | `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` (HTTP success), `CreateEntryControllerTest#unknownWaitlistReturns404WithoutInsert` (HTTP from service with empty lookup), `PostgresWaitlistStorageTest#validMissingIdsRemainEmptyAndServicesReturnNotFound` (real lookup) |
| AD-09 | Parent ID | Malformed `abc` | Adapter raises 400 `INVALID_REQUEST` on lookup and insert | `PostgresWaitlistStorageTest#malformedWaitlistIdsAreBadRequestsAcrossStoragePaths` |
| AD-10 | Capacity 2 | One CALLED plus one SERVED and one CANCELLED. Insert one WAITING at active count 1, then retry at active count 2 | First insert succeeds, second raises 422 `CAPACITY_EXCEEDED`. WAITING and CALLED consume capacity | `PostgresWaitlistStorageTest#capacityIncludesCalledButExcludesTerminalEntries` (enforcement), `CreateEntryControllerTest#fullWaitlistReturns422` (HTTP mapping) |
| AD-11 | Minimum capacity 1 | Two competing inserts from active count 0 | One succeeds and one receives 422. One row remains | `PostgresWaitlistStorageTest#competingInsertsCannotExceedCapacity` |

## GET /waitlists/{id}

| ID | Resource | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| WL-01 | Existing empty waitlist | Valid, zero entries, no client header | 200 and empty entries array | `WaitlistQueryControllerTest#emptyWaitlistReturns200WithNoEntries` |
| WL-02 | Existing nonempty waitlist | Valid, WAITING priorities 5 and 1 plus a CALLED entry, no client header | 200, priority-ranked WAITING entries first, then CALLED with null position and estimate | `ReadPathApiTest#getWaitlistReturnsEntriesInRankOrder` (integration), `WaitlistQueryServiceTest#returnsWaitingEntriesFirstThenTheRest` (service), `WaitingOrderTest#earlierInsertionBreaksPriorityTies` (model) |
| WL-03 | Parent ID | Well-formed absent UUID versus malformed `invalid-id` | 404 `NOT_FOUND` versus 400 `INVALID_REQUEST` | `ReadPathApiTest#getWaitlistMissingReturns404`, `ReadPathApiTest#getWaitlistInvalidIdReturns400` |

## GET /waitlists/{id}/entries/{entryId}

| ID | Resource | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| EN-01 | Existing WAITING entry in requested waitlist | Valid, 0, 1, and 2 entries ahead, no client header | 200, position 1, 2, 3 and estimate 0, 5, 10 minutes with no samples and a 5-minute fallback | `ReadPathApiTest#getWaitingEntries` |
| EN-02 | Existing non-WAITING entry in requested waitlist | Valid, CALLED, SERVED, CANCELLED | 200 with null position and estimate | `ReadPathApiTest#getNonWaitingEntry` (three enum cases) |
| EN-03 | Valid UUIDs | Absent waitlist, absent entry in existing waitlist, or entry belonging to another existing waitlist | 404 `NOT_FOUND` | `ReadPathApiTest#getMissingWaitlist`, `ReadPathApiTest#getMissingEntry`, `ReadPathApiTest#getEntryFromAnotherWaitlist` |
| EN-04 | IDs independently | Malformed parent with UUID entry ID, or existing parent with malformed entry ID; malformed value `invalid-id` | 400 `INVALID_REQUEST` | `ReadPathApiTest#getEntryWithInvalidIds` |

## Estimate history and completion accounting

These rows describe outputs and persisted effects derived from internal completion history.

| ID | History or state | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| EN-05 | No samples | One or two ahead, configured time 5 minutes | Estimate 5 or 10 minutes | `WaitEstimateTest#usesFallbackWhenThereAreNoSamples` (model), `EntryRulesServiceTest#ranksAndEstimatesUsingModel` (service), `ReadPathApiTest#getWaitingEntries` (HTTP) |
| EN-06 | One or more samples | One 40-second sample with one ahead. Two samples totaling 80 seconds with two or three ahead | Cumulative mean times entries ahead, rounded up to 1 minute in the first case and 2 minutes in the others | `WaitEstimateTest#usesCumulativeHistoryAndRoundsUpOnlyAtTheEnd` (model), `EntryRulesServiceTest#usesRecordedHistoryForRankedWaitingEntries` (service), `ReadPathApiTest#completionChangesEstimatesOnEveryWaitingResponseIncludingCachedEntries` (HTTP, first case and fresh estimates across GET, add, and PATCH) |
| EN-07 | Rounding boundary | Three ahead, three samples totaling 60,000 or 60,001 ms | 1 minute at the exact boundary and 2 minutes immediately above it | `WaitEstimateTest#usesCumulativeHistoryAndRoundsUpOnlyAtTheEnd` (model) |
| EN-08 | Numeric saturation and intermediate overflow | Two ahead and fallback `Integer.MAX_VALUE`, or one sample totaling `Long.MAX_VALUE`. Also two ahead with total and count both `Long.MAX_VALUE` | First two estimates cap at 2,147,483,647 minutes. Large total and count still produce 1 minute in the third case | `WaitEstimateTest#avoidsOverflowInIntermediateArithmeticAndCapsTheResult` (model) |
| PA-14 | Completion accounting | Repeated PATCH to SERVED and concurrent completions | One sample per completed entry. Deletion preserves accumulated history. | `ReadPathApiTest#completionChangesEstimatesOnEveryWaitingResponseIncludingCachedEntries`, `PostgresWaitlistStorageTest#concurrentCompletionsRecordEachEntryOnceAndKeepHistoryAfterDeletion` |
| PA-15 | Completion history after Redis invalidation | Complete a 40-second sample, invalidate the payload and order, then read the served and waiting entries | Redis rebuilds the completed payload and waiting order. The estimate for one entry ahead remains 1 minute | `ReadPathApiTest#completionChangesEstimatesOnEveryWaitingResponseIncludingCachedEntries` |

## POST /waitlists/{id}/serve-next

| ID | Resource | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| SN-01 | Existing waitlist and no request body | Zero entries, or entries already CALLED with zero WAITING | 204 with empty body | `ReadPathApiTest#serveNextOnEmptyWaitlist`, `ReadPathApiTest#serveNextUsesInsertionOrderForEqualPriority` (third call) |
| SN-02 | Existing waitlist and no request body | One WAITING remaining, or multiple WAITING with priorities 5 and 1 or equal priority 3 | 200, selected entry becomes CALLED. Higher priority first, earlier insertion breaks ties | `ReadPathApiTest#serveNextUsesInsertionOrderForEqualPriority` (first and second calls), `ReadPathApiTest#serveNextUpdatesDatabaseAndWritesCacheThrough` |
| SN-03 | Parent ID | Well-formed absent UUID versus malformed `invalid-id` | 404 `NOT_FOUND` versus 400 `INVALID_REQUEST` | `ReadPathApiTest#serveNextOnMissingWaitlist`, `ReadPathApiTest#serveNextWithInvalidId` |
| SN-04 | Simultaneous claim | Two callers with one or two WAITING entries | Distinct claims when two are available, otherwise one claim and one 204 | `StoreConsistencyTest#overlappingServeNextClaimsTwoEntriesOrOneEntryAnd204` |

## PATCH /waitlists/{id}/entries/{entryId}

| ID | Input or precondition | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| PA-01 | WAITING entry and field presence | Status CALLED only, CALLED with priority null, CALLED with priority 5 | 200 with CALLED and priority 1, 1, 5 respectively. No waiting information | `PatchEntryControllerTest#statusAndBothReturnNullWaitingInformation` |
| PA-02 | WAITING entry and priority | Priority-only 2, 4, 5, numeric string `"5"`; boundary 1 as same-value no-op; explicit null status with priority 1 | 200 with resulting priority and preserved state | `PatchEntryControllerTest#priorityOnlyReturnsDerivedRankingAndStoredTimestamp`, `PatchEntryControllerTest#repeatedValueReturns200WithoutWrite` |
| PA-03 | Field presence | Neither supplied `{}`, both null | 400 `INVALID_REQUEST`, no writes | `PatchEntryControllerTest#invalidRequestsReturn400WithoutMutation` (HTTP), `PatchEntryServiceTest#rejectsEmptyAndNullRequestsBeforeReading` |
| PA-04 | Priority business validation | `-1`, `0`, `6`, including CALLED plus 6 | 400 `INVALID_REQUEST` before persistence, no partial update | `PatchEntryControllerTest#invalidRequestsReturn400WithoutMutation`, `PatchEntryServiceTest#rejectsInvalidPriority` |
| PA-05 | JSON binding | Absent body, JSON null, malformed `{`, unknown enum `QUEUED` alone or with valid priority 2, priority `"abc"`; floating tokens `5.9`, `4.5`, `5.0`, `5e0` | Framework 400, no partial update | `PatchEntryControllerTest#invalidRequestsReturn400WithoutMutation`, `PatchEntryControllerTest#floatingPointPriorityReturns400BeforePersistence` |
| PA-06 | Active entry | Actual priority change 1→5 in WAITING and CALLED | Allowed, CALLED preserves its call timestamp | `PatchEntryServiceTest#priorityOnlyRecalculatesAndPreservesCalledAt`, `PatchEntryServiceTest#calledPriorityOnlyPreservesCalledAt` |
| PA-07 | Terminal entry | Actual change 1→5 in SERVED or CANCELLED | 400 `INVALID_REQUEST`, no write | `PatchEntryServiceTest#terminalPriorityChangesRejected` (both enum cases) |
| PA-08 | Existing entry | Current status, priority, or both repeated. WAITING tests each presence pattern; CALLED, SERVED, and CANCELLED test both | Successful no-op, unchanged revision. WAITING retains waiting information | `PatchEntryServiceTest#repeatedValuesNeverWrite`, `PatchEntryControllerTest#repeatedValueReturns200WithoutWrite` |
| PA-09 | Changed state | WAITING→CALLED/CANCELLED and CALLED→SERVED/CANCELLED | Allowed | `EntryTransitionsTest#allowsWaitingToCalledAndCancelled`, `EntryTransitionsTest#allowsCalledToServedAndCancelled` (model), `PatchEntryServiceTest#calledTransitionsPreserveCalledAtAndValidatePriorityAgainstCurrentState` (both target states), `PatchEntryControllerTest#statusAndBothReturnNullWaitingInformation` and `PatchEntryControllerTest#terminalStateCannotBeLeftBySecondPatch` (representative HTTP transitions) |
| PA-10 | Changed state | WAITING→SERVED, CALLED→WAITING, or either terminal state→any other state | Model rejects; representative CANCELLED→WAITING plus valid priority 2 returns 400 `INVALID_STATE_TRANSITION` with no second write | `EntryTransitionsTest#rejectsIllegalTransitions` (each pair listed individually), `PatchEntryControllerTest#terminalStateCannotBeLeftBySecondPatch` |
| PA-11 | Model transition predicate | Diagonal pairs for WAITING, CALLED, SERVED, CANCELLED | Predicate returns false; service no-op is covered by PA-08 | `EntryTransitionsTest#rejectsIllegalTransitions` |
| PA-12 | Resource lookup | Absent parent, absent entry, entry in another existing parent | 404 `NOT_FOUND` | `PatchEntryControllerTest#missingWaitlistReturns404`, `PatchEntryControllerTest#missingEntryReturns404`, `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` (cross-parent and original row unchanged) |
| PA-13 | IDs independently | Malformed parent `abc` or entry `abc` with an existing parent | Adapter raises 400 `INVALID_REQUEST` at the corresponding lookup | `PostgresWaitlistStorageTest#malformedWaitlistIdsAreBadRequestsAcrossStoragePaths`, `PostgresWaitlistStorageTest#malformedEntryIdsAreBadRequestsAcrossStoragePaths` |

## DELETE /waitlists/{id}/entries/{entryId}

| ID | Resource | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| DE-01 | Entry in requested waitlist | Valid WAITING, CALLED, SERVED or CANCELLED | Deletion removes row for every state. HTTP 200 for WAITING, next DELETE returns 404 | `PostgresWaitlistStorageTest#deleteAndFindAreScopedToWaitlist` (all four states), `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` (HTTP and store removal) |
| DE-02 | Resource lookup | Absent waitlist, absent entry, entry belongs to another existing waitlist | 404 `NOT_FOUND`. Cross-parent request preserves original row | `DeleteEntryControllerTest#unknownWaitlistReturns404WithoutDelete`, `DeleteEntryControllerTest#unknownEntryReturns404`, `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` |
| DE-03 | IDs independently | Malformed `abc` parent or malformed `abc` entry in an existing parent | Adapter raises 400 `INVALID_REQUEST` | `PostgresWaitlistStorageTest#malformedWaitlistIdsAreBadRequestsAcrossStoragePaths`, `PostgresWaitlistStorageTest#malformedEntryIdsAreBadRequestsAcrossStoragePaths` |

## POST /waitlists/{waitlistId}/webhooks

These are registration request partitions. The registration test uses PostgreSQL and a loopback
HTTP receiver with private delivery addresses enabled for the test.

| ID | Input or precondition | Class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| WH-01 | Existing waitlist and nonblank client header | Valid `http://127.0.0.1:<port>`, then the same URL with `/replacement` | 200 with waitlist ID and URL. A new registration replaces the stored URL | `WebhookApiTest#registrationReplacesUrlAndRejectsInvalidRequests`, `WaitlistWebhookServiceTest#registersHttpAndHttpsUrls` |
| WH-02 | URL syntax and scheme | Invalid `ftp://example.test/a`, `http://`, `http://bad host` | 400 `INVALID_REQUEST` | `WebhookApiTest#registrationReplacesUrlAndRejectsInvalidRequests`, `WaitlistWebhookServiceTest#rejectsInvalidUrlsBeforeAccessingStorage` |
| WH-03 | URL field | Invalid omitted, null, empty string, or single space | 400 `INVALID_REQUEST`. The registered URL is preserved | `WebhookApiTest#registrationReplacesUrlAndRejectsInvalidRequests`, `WaitlistWebhookServiceTest#rejectsInvalidUrlsBeforeAccessingStorage` |
| WH-04 | Waitlist ID and valid URL | Well-formed UUID for an absent waitlist | 404 `NOT_FOUND` | `WebhookApiTest#registrationReplacesUrlAndRejectsInvalidRequests`, `WaitlistWebhookServiceTest#returnsNotFoundWhenWaitlistDoesNotExist` |

## Webhook delivery side effects

| ID | Mutation or receiver state | Representative case | Expected result | Test |
| --- | --- | --- | --- | --- |
| WD-01 | Registered receiver accepts JSON POST | Committed priority PATCH, serve-next, SERVED PATCH, and DELETE. Entry creator is `entry-creator` and mutation caller is `cli-1` | Receiver returns 204. Each event contains exactly `waitlistId`, `entryId`, `status`, and the initiating `clientInstance` (`cli-1`) | `WebhookApiTest#committedMutationsDeliverExactlyTheEventFields`, `PatchEntryServiceTest#allowedTransitionSetsCalledAtAndUsesDatabaseTimestamp` |
| WD-02 | Registered receiver rejects delivery | Receiver returns 503 after serve-next | Original API response stays 200 and the persisted entry remains CALLED | `WebhookApiTest#receiverFailureLeavesMutationSuccessful` |
| WD-03 | No committed change | Empty serve-next, no-op or invalid PATCH, missing PATCH or DELETE, rolled-back DELETE | No event received | `WebhookApiTest#emptyNoOpInvalidAndMissingMutationsEmitNothing`, `WebhookApiTest#rolledBackDeleteEmitsNothing`, `PatchEntryServiceTest#repeatedValuesNeverWrite` |

## URL routing

For each row, `ClientInstanceControllerTest#missingPathSegmentUsesFrameworkRouting` sends the
literal URL with the indicated verb and checks the framework response path and status.
`wl` and `e` are inert path placeholders in this test because no storage lookup occurs.

| ID | Target endpoint | Omitted segment and representative | Expected result |
| --- | --- | --- | --- |
| RT-01 | Add entry | Parent, POST `/waitlists/entries` | 405, path matches GET waitlist |
| RT-02 | Get waitlist | Parent, GET `/waitlists` | 405, path matches create waitlist |
| RT-03 | Get entry | Parent, GET `/waitlists/entries/e`; entry, GET `/waitlists/wl/entries` | 404 and 405 respectively |
| RT-04 | Serve next | Parent, POST `/waitlists/serve-next` | 405, path matches GET waitlist |
| RT-05 | Patch entry | Parent, PATCH `/waitlists/entries/e`; entry, PATCH `/waitlists/wl/entries` | 404 and 405 respectively |
| RT-06 | Delete entry | Parent, DELETE `/waitlists/entries/e`; entry, DELETE `/waitlists/wl/entries` | 404 and 405 respectively |

## Client instance header

| ID | Preconditions | Equivalence class and representatives | Expected result | Test |
| --- | --- | --- | --- | --- |
| CI-01 | Valid payload and route for each write | Invalid omitted, empty, one space, one tab | 400 `INVALID_REQUEST`, header-specific message, no store access | `ClientInstanceControllerTest#writeRejectsMissingOrBlankHeader` (all four values for POST create/add/serve-next/webhooks, PATCH, DELETE) |
| CI-02 | Valid write input | Nonblank `cli-1` or previously unseen `new-creator` | Accepted subject to normal endpoint validation | `CreateWaitlistControllerTest#validPostReturns200WithGeneratedIdAndSettings`, `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` |
| CI-03 | Valid create | Surrounding whitespace in `"  new-creator  "` | 200 and storage receives trimmed `new-creator` | `CreateWaitlistControllerTest#validPostReturns200WithGeneratedIdAndSettings` (HTTP and persistence argument) |
| CI-04 | Entry previously created by `cli-1` | PATCH as another nonblank identifier, `another-client` | 200 and stored creator remains `cli-1` | `StoreConsistencyTest#addPatchDeleteAndServeNextKeepRedisAlignedWithPostgres` |
| CI-05 | Valid GET resource | No client header | 200 | `WaitlistQueryControllerTest#emptyWaitlistReturns200WithNoEntries`, `ReadPathApiTest#getWaitlistReturnsEntriesInRankOrder`, `ReadPathApiTest#getWaitingEntries` |
| CI-06 | Entry creator differs from mutation caller | Entry created by `entry-creator` and mutated by `cli-1` | Webhook POST identifies `cli-1` as the initiating client instance | `WebhookApiTest#committedMutationsDeliverExactlyTheEventFields`, `PatchEntryServiceTest#allowedTransitionSetsCalledAtAndUsesDatabaseTimestamp` |

The header identifies the creating instance and satisfies the write precondition. The service
accepts nonblank values without a registry or ownership check.

## Unit-level partitions

| Unit | Input or state class | Representative cases | Expected behavior | Test methods |
| --- | --- | --- | --- | --- |
| WaitEstimate | Applicable with no samples | Two ahead, five configured minutes | 10 minutes | `WaitEstimateTest#usesFallbackWhenThereAreNoSamples` |
| WaitEstimate | Applicable with samples | Three ahead with three samples totaling 60,000 or 60,001 ms | Round the final estimate up to one or two minutes | `WaitEstimateTest#usesCumulativeHistoryAndRoundsUpOnlyAtTheEnd` |
| WaitEstimate | Extreme valid totals or counts | Maximum fallback or history total with two ahead, including a maximum sample count | Cap at the API integer maximum when needed and avoid intermediate overflow | `WaitEstimateTest#avoidsOverflowInIntermediateArithmeticAndCapsTheResult` |
| WaitEstimate | Zero, absent, or negative entries ahead | Zero, empty, and minus one with and without history | Return zero, return empty, or throw `IllegalArgumentException`, respectively | `WaitEstimateTest#returnsZeroForFirstAndEmptyForNonWaitingEntries`, `WaitEstimateTest#rejectsNegativeEntriesAhead` |
| WaitingOrder | Waiting entries with different or equal priorities | Priority five versus one, or equal priority with different insertion times | Higher priority first, with earlier insertion breaking ties | `WaitingOrderTest#higherPriorityRanksBeforeLowerPriority`, `WaitingOrderTest#earlierInsertionBreaksPriorityTies` |
| WaitingOrder | Waiting and non-waiting entries | Waiting target among mixed statuses, or a non-waiting target | Exclude non-waiting entries and return one-based position only for waiting targets | `WaitingOrderTest#nonWaitingEntriesAreExcludedFromRank`, `WaitingOrderTest#positionIsOneBasedAmongWaitingEntries`, `WaitingOrderTest#positionEmptyWhenNotWaiting` |
| EntryTransitions | Allowed and disallowed status pairs | WAITING to CALLED or CANCELLED, CALLED to SERVED or CANCELLED, same status, skipped step, or terminal origin | Accept the allowed transitions and reject the remaining pairs | `EntryTransitionsTest#allowsWaitingToCalledAndCancelled`, `EntryTransitionsTest#allowsCalledToServedAndCancelled`, `EntryTransitionsTest#rejectsIllegalTransitions` |
| EntryTransitions | Active or terminal entry | WAITING and CALLED versus SERVED and CANCELLED | Allow priority changes only while active | `EntryTransitionsTest#priorityChangeOnlyWhileActive` |
| WaitlistWebhookService | Valid callback URL with an existing or missing waitlist | HTTP with explicit port, HTTPS with a query, or a valid URL for a missing waitlist | Return saved registration or report `NOT_FOUND` | `WaitlistWebhookServiceTest#registersHttpAndHttpsUrls`, `WaitlistWebhookServiceTest#returnsNotFoundWhenWaitlistDoesNotExist` |
| WaitlistWebhookService | Invalid callback URL | Null, empty, blank, malformed, unsupported scheme, missing host, user info, fragment, or port outside 1–65535 | Report `INVALID_REQUEST` before accessing storage | `WaitlistWebhookServiceTest#rejectsInvalidUrlsBeforeAccessingStorage` |
| Waitlist | Negative completion aggregates | Duration −1 with count zero, or duration zero with count −1 | Throw `IllegalArgumentException` | `WaitlistTest#rejectsNegativeServedStatistics` |
| Entry | Absent or present service duration | Null, zero, 40 ms, and minus one | Preserve null and nonnegative values and throw `IllegalArgumentException` for negative duration | `EntryTest#rejectsNegativeServiceDurationAndAllowsMissingOrNonnegativeDuration` |
