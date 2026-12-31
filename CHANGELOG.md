# Changelog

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
