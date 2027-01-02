# Changelog

## 0.3.0 (2027-01-02)

The agency signs new rules twelve days before the start, and they begin while applications are under way:

- Six requests for a change say what each of them would touch, what else was possible and who decided. Four are done,
  one was refused, one waits for 0.4. `make impact` lists what rests on a rule, and afterwards how well a change was
  foreseen.
- From 1 March 2027 an application may name up to ten buildings, equipment without a generator gets a larger share, and
  an association may come back for its other buildings. What was registered before that day is counted by the older
  rules to its end.
- An applicant may withdraw an application until it is decided, and file another one at once.
- Terms follow article 33 of the law: up to ten days are working days, and none ends on a day off. **0.1 and 0.2 counted
  them too short.** The terms that are running are counted again at every start, and whoever got a longer one is told.
- Version 2 of the API has all of this. Version 1 stays as it was until 1 October 2027, and every answer of it says so.
- The applications under way move to the newest model of the process, so new rights are theirs, too.
- `make board` shows the requests and the documents in ClickUp to those who do not open a repository.

Repaired:

- Whoever decided about an application in the very moment of its reminder got a 500. Now the service tries it again.
- With many applications waiting for a register, the service took half a minute to stop. Now it ends one question and
  leaves the others to the next start.
- An answer of the buildings register that came in the very moment when the day of waiting was over could end in a
  deadlock. The application went on all the same, but with an error in the log.
- `make audit` failed on a machine that had not built the modules before, the pipeline among them.

From 0.2.0: stop both services and **copy both databases first**, because 0.2 cannot read what 0.3 makes of them. [The
page for whoever is on duty](analysis/duty.md#оновлення-з-версії-02) has the steps, and a list for the lawyer: cases
that the older versions have closed too early.

## 0.2.0 (2026-12-31)

The money no longer depends on the applicant's word, and applicants get letters:

- The register of buildings says how many floors a house has, over the REST side of Trembita. If it is silent for a day,
  the case goes on to the specialist, who is told so. One building is paid for once, even by two decisions at the same
  moment.
- Every message to an applicant is repeated by a letter. It goes through RabbitMQ to a service of its own and from there
  to a mail server. None is lost if any of them dies on the way, and the case shows how each letter ended.
- One address tells whoever is on duty which neighbour is silent and since when, and one page says what to do about it.
- The analysis has grown by three interviews, two descriptions of exchanges with their contracts (OpenAPI and AsyncAPI),
  and the requirements that came out of them. The API is 1.1: there are new fields, and no links any more in what an
  employee writes to an applicant.
- `make drill` stops the mail server, the letters service and the broker, too, while letters are on their way.

From 0.1.0: `make up` adds the new passwords, databases and tables, and the applications under way go on. The address
`/actuator/health` is closed now. Ask `/actuator/health/readiness` instead.

## 0.1.0 (2026-12-29)

An application goes the whole way, from the interviews about it to the decision:

- The analysis, in Ukrainian: five interviews, the goals, the process as it is and as it will be, requirements with
  criteria that a test can check, rules, use cases, data, a glossary and open questions.
- The process model and the decision tables are not only drawn: the service runs these very files.
- The API contract, from which the code of the service is generated, and a Postman collection that plays ten scenarios.
- The exchange with the state register of companies through Trembita, described and built against a simulator that can
  fail in four ways.
- A table that says for every criterion which test or scenario has proved it in the last run.
