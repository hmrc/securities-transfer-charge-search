
# Glossary

| Term             | Definition                                                                                     |
|------------------|------------------------------------------------------------------------------------------------|
| Transfer summary | A subset of transfer details used to give user user enough information to identify a transfer. |
| Time window      | A period of whole days.                                                                        |
| Search criteria  | The criteria by which transfer summaries can be searched.                                      |
| Submission       | A group of one or more transfers that were submitted together.                                 |
| Submission ID    | A unique identifier for a submission.                                                          |

# Summary
This service provides the ability to find summaries of historical transfers.

This can be done by:

Providing a time window in which to search, or
Providing a search term:
e.g. a SubmissionId, UTRN, buyer name etc.
Full list of options is still to be decided.

### Authorisation

Every dashboard endpoint takes an `stcId` in the path. Callers are authorised by an STC enrolment on their auth session, and the `stcId` they ask about must be the one on that enrolment. This is the same model as `securities-transfer-charge-submissions`.

| | |
|---|---|
| Enrolment key | `HMRC-STC-ORG` |
| Identifier name | `STCID` |
| State | must be `Activated` |

| Outcome | Response |
|---------|----------|
| No valid auth session | `401` |
| No activated STC enrolment, or its `STCID` differs from the `stcId` in the path | `403` with `{ "error": "not entitled to the requested STC ID" }` |

The check runs in `StcEntitledAction` before ETMP is called. The key and identifier name are configured under `auth.stc-enrolment.key` and `auth.stc-enrolment.identifier` in `application.conf`, and must stay in step with the front-end and submissions services.

### License

This code is open source software licensed under the [Apache 2.0 License]("http://www.apache.org/licenses/LICENSE-2.0.html").