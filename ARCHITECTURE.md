# Architecture

[The analysis](analysis/README.md) says what the service does and why. This page says how it is built, what happens when
something breaks, and what each decision costs.

## What must never happen

- **An application gets lost or becomes two**, whatever crashes and whenever.
- **Somebody else's failure becomes the applicant's fault.** An answer from a register that makes no sense never means
  "not found".
- **One building is paid for twice**, even if two decisions about it are confirmed at the same moment.
- **A machine refuses.** It compares and counts. One person reviews, and another one confirms.
- **Anybody is refused unheard.**
- **An applicant is told something in the application and never gets the letter about it.** If there is no better way,
  the same letter comes twice.
- **What was decided or done gets rewritten**, even by somebody who has the password of the service.
- **An association sees an application that is not its own**, or the log, the engine or the page for whoever is on duty
  learns a person's name.

## In numbers

| | |
|---|---|
| Applications | 412 in ten months on paper. The last day of a call may bring 2,000 in one hour (NFR-05) |
| Questions to the registers | Two to ЄДР for an application, and one to the register of buildings for each of its buildings, at most one a second to either. After that hour the last application waits about seven minutes for its turn |
| An answer from a register | Has ten seconds. Later it counts as silence, and the question is asked again every 15 minutes: to ЄДР for as long as it takes, to the register of buildings for a day |
| Letters | Two to four for an application, at most one a second. The 2,000 of that hour take 34 minutes |
| A letter that the mail server puts off | Goes again after 1, 2, 4 and up to 30 minutes, for three days |
| A service that died in the middle of a question | Asks it again about half a minute after its start |
| A start after a new day off | Counts the terms of the applications under way again. With 2,000 of them, each with a new message, that took nine seconds on four processors |
| A start with a newer model | Moves the applications under way to it. With 2,000 of them that took 13 seconds on four processors |
| A letters service that died in the middle of a letter | Sends it again after ten minutes, the others at once |
| Connections to the database | Ten, and five for the letters service. A request waits five seconds for a free one |
| A request | 256 KB at most |

## When something fails

| Call | The other side is down | It is slow | It comes twice, or we die right after it |
|---|---|---|---|
| An applicant's program to the service | Nothing is registered. The program sends the same request with the same `Idempotency-Key` again | The same | The key finds the application that is already there. A second correction, explanation, review or decision gets `WRONG_STATUS` |
| Each service to its database | A request gets a 500 within five seconds, `/actuator/health/readiness` says 503. The service finds the database again by itself | A request that waits for a database that froze ends after 30 seconds, a new one after five. When the database goes on, so does the service | An application, its number, its history, its messages with their letters and the state of its process change in one transaction |
| The service to ЄДР | The application is registered all the same. Its process waits 15 minutes and asks again | After ten seconds it counts as down. The other applications wait behind it, because there is one question at a time | Every question has an identifier, and an answer to another one is no answer. A question is written down before it is asked. One that was cut off is asked again when the lock of its task runs out. Told to stop, the service ends one question and leaves the others to the next start |
| The service to the register of buildings | The process asks every 15 minutes for a day, and the day is for all buildings of an application together. Whichever was asked about in vain the fewest times comes next, so one damaged record does not hold up the others. Then the case goes to the specialist, who reads for which buildings nobody has confirmed the floors | The same. ЄДР does not notice: each register has a worker of its own | The same as with ЄДР, and an answer about another building is no answer |
| The service to the broker | The letters wait in a table. Nothing else notices | After five seconds it counts as down, and the letter goes again a second later | The letters service knows the letter by its number. If a letter has no end after an hour, it is handed over once more, because a broker that has lost its queues tells nobody |
| The broker to either service | The events wait in a queue on its disk | The same | It forgets an event only when the service has it in the database. The second one changes nothing |
| The letters service to the mail server | All letters wait. Once a minute one of them tries whether the server is back. What has waited for three days is given up, and the case says so | It has 30 seconds for each answer. A letter that gets none is put off, and the others go on | **The same letter comes twice**, with the same `Message-ID` |
| A timer of the process | It is a row in the database. What came due while the service was away happens after the start, unless the term has become longer in the meantime | | It is gone in the same transaction as its effect |
| The move to a newer model | One application that cannot move stays with its old one. It stops with an incident if it comes to a step that the program has changed since. The log says so, and every start tries to move it again | The service is not ready before all have moved | An application and its variables move in one transaction |
| A migration to its database | The service does not start | It gives up after waiting five seconds for a lock | It can be repeated. A second run changes only the password for Cockpit |

**A mistake of ours is something else than a silent register.** An application on which the program breaks three times
stops, and Cockpit shows an incident. The others go on. Every start gives the stopped ones another attempt, because the
version that starts may be the one without the mistake. An event that does not follow its contract is put aside into the
queue `letters.dead`, and the next one gets its turn.

**Two in the same moment.** An application waits for whoever has it first. When a person meets a timer of the engine,
the engine lets one of them pass and turns the other one back. The service then tries the person's action again, up to
three times. What it finds there is what the first has left: either the action still fits, or the answer is
`WRONG_STATUS`. The worker with the answer of a register does not try again. When the application has been withdrawn
meanwhile, or the day of waiting has just ended, nobody needs the answer: it is thrown away, and the log has one line
about it.

`make drill` breaks the running stand: the service is killed in the middle of a question to a silent register, the
database stops, and at last the mail server, the letters service and the broker, while letters are on their way.
`RestartIT`, `StoppedApplicationIT` and `CrashIT` do the same kind of thing in every build. `UpgradeIT` and
`UpgradeFrom02IT` take the databases that older versions left behind and bring every application in them to its end.

What is left:

- Zabbix hears of a silent neighbour, but not of an incident. That one is in the log as an error, with the application's
  identifier, and Cockpit shows it to whoever looks.
- The pauses between two questions and between two letters belong to one process each. A second instance would double
  the rate, so the limits have to move into the database before there is one. Two letters services would also need
  clocks that agree to a few minutes: to one that is far ahead, a letter on its way looks forgotten, and it sends
  another copy.
- A letter that the mail server takes and sends back later counts as accepted. Nobody reads what comes back (Q-16).
- The database knows a building by its identifier, and an older application may have none. If that building comes again
  under its identifier, no constraint stops it. The case file shows the specialist which addresses this association was
  paid for, and the rest is up to a person.

## What it is made of

![Who speaks to whom](analysis/uml/components.svg)

*Applicants and the agency's people speak to the API. Whoever is on duty looks into Cockpit. The service and the engine
are one program with one database. Both registers are reached through the agency's own security server of Trembita.
Letters go through a broker to a service of their own, and only that one knows the mail server. On the stand a simulator
takes the place of Trembita and the registers, and a mailbox that of the mail server.*

| Module of the service | Owns | May use |
|---|---|---|
| `rules` | terms, money, statuses, the comparison of names. Plain Java | nothing |
| `api` | both versions of the contract. Generated from [analysis/api](analysis/api/README.md) in every build | nothing |
| `cases` | applications, reviews, decisions, the history, every text that people get, the letters that wait, which neighbour is silent, and what it needs from the process and the registers, as interfaces | `rules` |
| `registry` | the questions to both registers and the reading of their answers | `cases`, `rules` |
| `process` | the engine: messages, steps, variables, and the workers that ask the registers | `cases`, `rules` |
| `letters` | the way of a letter to the broker, and the news of how it ended | `cases`, `rules` |
| `access` | who may call what | `cases`, `api` |
| `web` | the way between the contract and `cases`, every error that a client sees, and the page for whoever is on duty | `cases`, `rules`, `access`, `api` |
| `stand` | a sign-in without a password and a clock that can be moved, only with the profile `stand` | `access` |

`ArchitectureTest` holds the code to this table, and to five rules more: only `process`, `stand` and `Migration` know
the engine, only `letters` knows the broker, `cases` knows nothing of HTTP, `rules` knows no framework, and everybody
asks the clock for the time.

| Beside it | |
|---|---|
| `letters` | the letters service, a program with a database of its own. It shares with the service the [contract of the events](analysis/integrations/letters.asyncapi.yaml) and `broker` |
| `broker` | a small library for both: it hands an event over and waits for the receipt, and it reads one only if its type is the expected one |
| `registers` | the simulator of both registers. It shares nothing with the service but the example messages in [analysis/integrations/examples](analysis/integrations/examples) |
| `testkit` | what the tests of both services start: a database, a broker, a program in a process of its own |

Each service has a `Migration`, a program that runs before it, with the rights of the owner of the tables.

### If this changes, that is the place

| Change | Place |
|---|---|
| The order of the steps | `analysis/processes/to-be.bpmn` alone, as long as the steps are the same. Where an application can wait, a step keeps its identifier |
| The share or the cap of the money, how many buildings an application may have, whether an association may come back | `analysis/processes/grant-amount.dmn`, then `make tables` |
| A term | `rules/Deadlines.java`, and RULE-05 |
| A day off in the middle of the week | nothing in the code: [a row and a restart](analysis/duty.md#робочі-й-вихідні-дні) |
| What a message and its letter say | `cases/Wording.java` |
| A field of the application | `analysis/api/v2.openapi.yaml`. The compiler then leads to `web/Contract.java`, and a new migration follows |
| One more register | an interface in `cases`, a client in `registry`, a worker in `process`, a step on the diagram, and a line on the page for whoever is on duty. The register of buildings came this way |
| Another mail server | the settings of the letters service |
| One more program that sends letters | its user, its queue and its rights in `deploy/broker`. The letters service learns its name from the broker |
| A real sign-in | a bean that checks tokens, in the place of the one in `stand`. `access/Caller.java` names what it has to know about a person |
| Another engine | `process`, `stand` and `Migration` |

## Decisions and their price

**The diagram that people agreed on is what runs.** The engine executes `to-be.bpmn` and the decision tables as they
are. So the diagram cannot fall behind the program.
*Price:* the file carries technical attributes too, and an engine with 49 tables comes along.

**An application under way moves to the newest model at the next start.** It goes on from the step at which it waits,
and a right that is new belongs to it, too. Otherwise every old model would stay in use until its last application ends,
and for months two applicants would have different rights. Until all have moved, no register is asked and no timer goes,
because the steps of the program know only the newest model.
*Price:* a step at which an application can wait never changes its identifier. A rule that changes on a certain day has
to know that day itself. The more applications are under way, the longer the first start of a new version takes. And
every version is tested with the databases that the older ones have left behind.

**The engine lives inside the service and shares its database.** An application and the state of its process change in
one transaction. Two separate systems could disagree after any crash, and somebody would have to bring them together.
*Price:* they are updated together, and the load of one is the load of the other.

**A term is counted from what has happened, and every start counts it again.** The registration, the pauses and the
extension are facts, and the last day only follows from them. So a new day off or a corrected rule reaches the
applications that are under way, too.
*Price:* a new day off waits for a restart, and a start waits for the count.

**The tables change in one step, while the service is stopped.** There is one copy of it, and an update in the evening
disturbs nobody. To keep old and new columns side by side for a few versions, every program would have to write both, and
somebody would have to prove that they always agree.
*Price:* half a minute without the service, and the only way back is [a copy of the
databases](analysis/duty.md#оновлення-з-версії-02) from before.

**Registers are asked outside of a transaction.** An answer may take twenty seconds, and for so long nobody should hold
a connection or a lock. The process leaves a task, and a worker writes the question down, asks it, and stores the answer
together with the next step.
*Price:* a question that was cut off waits until the lock of its task runs out.

**For one register an application waits for ever, for the other one a day.** Without ЄДР nobody knows whether there is
anybody to pay. Without the register of buildings one number is missing, and a person can look it up in the technical
passport.
*Price:* two different ways on the diagram, and cases with a number that only the applicant has named. They say so.

**A letter takes a detour.** Its row is written in the same transaction as the message, a worker hands it to the broker,
and only then somebody speaks to the mail server. Sent from the request itself, a letter would be lost with every crash,
or tell of a decision that was rolled back a moment later.
*Price:* a table, a worker, and a second or two.

**Letters are a service of their own.** Two more programs of the agency write to applicants. Each would need the same
pauses, the same limit and the password of the same mail server.
*Price:* a broker, a second database, and a contract that two sides have to keep. For one program the table and a mail
client inside the service would be the right answer, and [the comparison](analysis/integrations/letters.md#чому-черга)
says so.

**Rather a second letter than none.** A mail server cannot be asked whether it has a letter already. If the letters
service dies between the server's answer and its own note, the letter goes again.
*Price:* now and then somebody reads the same twice.

**The page for whoever is on duty asks no neighbour.** A question to a register is always about somebody and needs a
reason. So the page tells how the last real ones went.
*Price:* when nobody applies, it says `UNKNOWN`, and it learns of a silent register from the first application, not
before.

**Operaton, not Camunda.** The free edition of Camunda 7 had its last release in October 2025, and Camunda 8 needs a
licence in production. Operaton continues Camunda 7 under the Apache licence, runs the same models, and Camunda Modeler
still draws them.
*Price:* a young project. That is one more reason why a single module knows it.

**The contract comes first.** The code that meets HTTP is generated from it. A change of the contract that the service
does not follow does not compile. The events are compared with `letters.asyncapi.yaml` by the tests of both services.
*Price:* `web/Contract.java`, which copies between the generated classes and the service's own.

**An old version of the API is a copy that nobody touches.** Programs of others release once a quarter, so version 1
goes on beside version 2 until 1 October 2027. It has a contract, generated classes and translations of its own, all
named `V1...`. They share nothing with version 2 but what lies behind it. So no change there can break a program that
nobody of us can see, and one commit removes it all. An application with several buildings it does not show at all: the
first of them alone would look like the whole.
*Price:* three hundred lines that stand there twice, for seven months. [Who still needs
them](analysis/duty.md#хто-ще-на-старій-версії-api) is kept in a table.

**What matters most is kept by the database, too.** One application at a time for an association, one payment for a
building, one decision for an application, nobody confirms their own review, the history only grows: each of these is a
constraint or a missing right, and a mistake in the program does not get past it.
*Price:* these rules stand in two places. `DatabaseRulesIT` breaks each of them on purpose.

**Numbers have no gaps**, because the records office counts by them. A number is taken in the transaction that uses it.
*Price:* applications are registered one after the other. At less than one a second this does not matter.

**The clock can be moved, on the stand only.** Nobody can wait thirty days to see an application become overdue. The
service and the engine ask one clock, and the profile `stand` puts a movable one in its place. That one begins on Monday,
1 February 2027, whenever somebody starts an empty stand: terms depend on the day of the week and on the first day of the
new order, and a scenario has to end the same way on every day of the year.
*Price:* the class is in every jar, asleep. So is the sign-in without a password, until version 0.4 brings a real one.

Left out on purpose:

- **A form for the applicants.** The contract, the collection, the mailbox and Cockpit show everything that 0.2 has to
  prove.
- **A copy of the register of buildings.** It would answer at once, and an old number of floors would decide about
  money.
- **A second broker.** Letters may wait for days, so one that comes back is enough.

## Threat model

| Who | Could try to | What is in the way |
|---|---|---|
| An association | read or change the application of another one | whose application it is, is compared with the token and never with what the request says. The answer is the same as for an application that never was |
| An association | break the service with what it sends | 256 KB, no unknown fields, no invisible characters. All mistakes in one answer, and no text of ours about the inside |
| An association | be paid twice for one building | whoever got money before has to name every building by its identifier, and no identifier is paid for twice. Where the first application had none, the specialist sees the old address next to the new one |
| An association | make the agency write to a stranger | not a word of the applicant's is in the letters, and one application makes two to four of them. Nothing stops somebody from filing and withdrawing all day, but every application is there under the code that has signed in |
| An employee | confirm their own review, or refuse unheard | the service, and for the first one a constraint in the database as well |
| An employee, or whoever has their password | send applicants to a false page | no links: the service does not take them, and every letter of the agency is known to have none |
| Whoever knows the password for Cockpit | complete a task past all rules | a list of allowed addresses in front of the engine, and seven rights inside it, all of them to read. `CockpitIT` tries the rest |
| Whoever has the password of a service's role | rewrite the history or a decision, or read the letters of all programs | the role has no right to change or delete them, and none to the database of the other service |
| A program that speaks to the broker | send letters in the name of another one, or read them | it writes only its own kind of event and reads only its own queue. The broker checks the name on every event. `BrokerRightsIT` tries the rest |
| A register, or somebody in the middle | answer about somebody else, read files, fill the memory | the identifier and the code have to match. No document types, 5 MB, ten seconds |
| Somebody on the way to the mail server | read addresses and texts | no letter leaves without encryption and a checked certificate. Only the stand switches it off |
| Somebody outside | learn from the page for whoever is on duty which register is down | the proxy does not let `/actuator` through. There are numbers of questions on it and no names |
| A library | bring a hole or something worse | locked versions, `make audit`, a week of waiting before an update |

Not in 0.2: a real sign-in (0.4), HTTPS (the service speaks HTTP and belongs behind a proxy that does), encryption
between the services, their database and the broker, which share one small network, a limit on how many requests one
association may send, and a record of which employee opened which case.
