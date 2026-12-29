# Architecture

[The analysis](analysis/README.md) says what the service does and why. This page says how it is built, what happens when
something breaks, and what each decision costs.

## What must never happen

- **An application gets lost or becomes two**, whatever crashes and whenever.
- **Somebody else's failure becomes the applicant's fault.** An answer from ЄДР that makes no sense never means "not
  found".
- **A machine refuses.** It compares and counts. One person reviews, and another one confirms.
- **Anybody is refused unheard.**
- **What was decided or done gets rewritten**, even by somebody who has the password of the service.
- **An association sees an application that is not its own**, or the log or the engine learns a person's name.

## In numbers

| | |
|---|---|
| Applications | 412 in ten months on paper. The last day of a call may bring 2,000 in one hour (NFR-05) |
| Questions to ЄДР | Two for an application, one after the other, at most one a second. After that hour the last application waits about seven minutes for its turn |
| An answer from ЄДР | Has ten seconds. Later it counts as silence, and the question is asked again every 15 minutes, for as long as it takes |
| A service that died in the middle of a question | Asks it again about half a minute after its start |
| Connections to the database | Ten. A request waits five seconds for a free one |
| A request | 256 KB at most |

## When something fails

| Call | The other side is down | It is slow | It comes twice, or we die right after it |
|---|---|---|---|
| An applicant's program to the service | Nothing is registered. The program sends the same request with the same `Idempotency-Key` again | The same | The key finds the application that is already there. A second correction, explanation, review or decision gets `WRONG_STATUS` |
| The service to its database | A request gets a 500 within five seconds, `/actuator/health/readiness` says 503. The service finds the database again by itself | A request that waits for a database that froze ends after 30 seconds, a new one after five. When the database goes on, so does the service | An application, its number, its history and the state of its process change in one transaction |
| The service to ЄДР | The application is registered all the same. Its process waits 15 minutes and asks again | After ten seconds it counts as down. The other applications wait behind it, because there is one question at a time | Every question has an identifier, and an answer to another one is no answer. A question is written down before it is asked. One that was cut off is asked again when the lock of its task runs out |
| A timer of the process | It is a row in the database. What came due while the service was away happens after the start | | It is gone in the same transaction as its effect |
| The migration to the database | The service does not start | It gives up after waiting five seconds for a lock | It can be repeated. A second run changes only the password for Cockpit |

**A mistake of ours is something else than a silent register.** An application on which the program breaks three times
stops, and Cockpit shows an incident. The others go on. Every start gives the stopped ones another attempt, because the
version that starts may be the one without the mistake.

`make drill` kills the running service in the middle of a question and then stops its database. `RestartIT` and
`StoppedApplicationIT` do the same kind of thing in every build.

What is left:

- Nobody is told about an incident. It is in the log as an error, with the application's identifier, and Cockpit shows
  it to whoever looks.
- The pause between two questions belongs to one process. A second instance would double the rate, so the limit has to
  move into the database before there is one.

## What it is made of

![Who speaks to whom](analysis/uml/components.svg)

*Applicants and the agency's people speak to the API. Whoever is on duty looks into Cockpit. The service and the engine
are one program with one database. ЄДР is reached through the agency's own security server of Trembita, and on the stand
a simulator takes the place of both.*

| Module | Owns | May use |
|---|---|---|
| `rules` | terms, money, statuses, the comparison of names. Plain Java | nothing |
| `api` | the contract. Generated from `openapi.yaml` in every build | nothing |
| `cases` | applications, reviews, decisions, the history, every text that people get, and what it needs from the process and from the register, as interfaces | `rules` |
| `registry` | the questions to ЄДР and the reading of its answers | `cases`, `rules` |
| `process` | the engine: messages, steps, variables, and the worker that asks the register | `cases`, `rules` |
| `access` | who may call what | `cases`, `api` |
| `web` | the way between the contract and `cases`, and every error that a client sees | `cases`, `rules`, `access`, `api` |
| `stand` | a sign-in without a password and a clock that can be moved, only with the profile `stand` | `access` |

`ArchitectureTest` holds the code to this table, and to four rules more: only `process`, `stand` and `Migration` know
the engine, `cases` knows nothing of HTTP, `rules` knows no framework, and everybody asks the clock for the time.

`Migration` is a program of its own that runs before the service, with the rights of the owner of the tables.
`registers` is the simulator. It shares nothing with the service but the example messages in
[analysis/integrations/examples](analysis/integrations/examples).

### If this changes, that is the place

| Change | Place |
|---|---|
| The order of the steps | `analysis/processes/to-be.bpmn` alone, as long as the steps are the same |
| The share or the cap of the money | `analysis/processes/grant-amount.dmn`, then `make tables` |
| A term | `rules/Deadlines.java`, and RULE-05 |
| A field of the application | `analysis/api/openapi.yaml`. The compiler then leads to `web/Contract.java`, and a new migration follows |
| One more register | an interface in `cases`, a module beside `registry`, a step on the diagram |
| A real sign-in | a bean that checks tokens, in the place of the one in `stand`. `access/Caller.java` names what it has to know about a person |
| Another engine | `process`, `stand` and `Migration` |

## Decisions and their price

**The diagram that people agreed on is what runs.** The engine executes `to-be.bpmn` and both decision tables as they
are. So the diagram cannot fall behind the program.
*Price:* the file carries technical attributes too, an engine with 49 tables comes along, and an application that is
under way ends by the model with which it began.

**The engine lives inside the service and shares its database.** An application and the state of its process change in
one transaction. Two separate systems could disagree after any crash, and somebody would have to bring them together.
*Price:* they are updated together, and the load of one is the load of the other.

**The question to ЄДР is asked outside of a transaction.** It may take twenty seconds, and for so long nobody should
hold a connection or a lock. The process leaves a task, and a worker writes the question down, asks it, and stores the
answer together with the next step.
*Price:* a question that was cut off waits until the lock of its task runs out.

**Operaton, not Camunda.** The free edition of Camunda 7 had its last release in October 2025, and Camunda 8 needs a
licence in production. Operaton continues Camunda 7 under the Apache licence, runs the same models, and Camunda Modeler
still draws them.
*Price:* a young project. That is one more reason why a single module knows it.

**The contract comes first.** The code that meets HTTP is generated from `openapi.yaml`. A change of the contract that
the service does not follow does not compile.
*Price:* `web/Contract.java`, which copies between the generated classes and the service's own.

**What matters most is kept by the database, too.** One live application for an association, one decision for an
application, nobody confirms their own review, the history only grows: each of these is a constraint or a missing right,
and a mistake in the program does not get past it.
*Price:* these rules stand in two places. `DatabaseRulesIT` breaks each of them on purpose.

**Numbers have no gaps**, because the records office counts by them. A number is taken in the transaction that uses it.
*Price:* applications are registered one after the other. At less than one a second this does not matter.

**The clock can be moved, on the stand only.** Nobody can wait thirty days to see an application become overdue. The
service and the engine ask one clock, and the profile `stand` puts a movable one in its place.
*Price:* the class is in every jar, asleep. So is the sign-in without a password, until version 0.4 brings a real one.

Left out on purpose:

- **Several services and a queue.** One owner, one transaction, one database: there is nothing to separate yet. The
  queue comes in 0.2, with something to exchange.
- **A form for the applicants.** The contract, the collection and Cockpit show everything that 0.1 has to prove.
- **Letters.** What the applicant is told can be read in the application. The mail comes in 0.2.

## Threat model

| Who | Could try to | What is in the way |
|---|---|---|
| An association | read or change the application of another one | whose application it is, is compared with the token and never with what the request says. The answer is the same as for an application that never was |
| An association | break the service with what it sends | 256 KB, no unknown fields, no invisible characters. All mistakes in one answer, and no text of ours about the inside |
| An employee | confirm their own review, or refuse unheard | the service, and for the first one a constraint in the database as well |
| Whoever knows the password for Cockpit | complete a task past all rules | a list of allowed addresses in front of the engine, and seven rights inside it, all of them to read. `CockpitIT` tries the rest |
| Whoever has the password of the service's role | rewrite the history or a decision | the role has no right to change or delete them |
| ЄДР, or somebody in the middle | answer about somebody else, read files, fill the memory | the identifier and the code have to match. No document types, 5 MB, ten seconds |
| A library | bring a hole or something worse | locked versions, `make audit`, a week of waiting before an update |

Not in 0.1: a real sign-in (0.4), HTTPS (the service speaks HTTP and belongs behind a proxy that does), a limit on how
many requests one association may send, and a record of which employee opened which case.
