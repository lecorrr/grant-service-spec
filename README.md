# Grant Service Spec

[![check](https://github.com/lecorrr/grant-service-spec/actions/workflows/check.yml/badge.svg)](https://github.com/lecorrr/grant-service-spec/actions/workflows/check.yml)

[Українською](README.uk.md)

A state agency pays housing associations a part of what they spend on backup power, so that lifts and water pumps work
when the grid is down. Applications come on paper, and every fourth decision is late. This project goes the whole way of
changing that: from eight interviews to requirements, a process model, contracts for an API and for events, an exchange
with two state registers, and on to a service that runs the very diagram people agreed on. Every acceptance criterion
names the test or the scenario that has proved it.

![The process model with live applications on it](docs/images/cockpit.png)

*The numbers are applications. Five wait for a specialist and one for the head of the department. Two associations have
to answer something, and one application waits for a state register that is down. It asks again every 15 minutes.*

**The agency, its programme, the people and all numbers about them are invented.** The laws, the register of companies
(ЄДР), the register of buildings and Trembita, over which state registers exchange data, are real. Nothing here talks to
them: a simulator stands in their place. The service that the register of buildings would have to offer does not exist
yet. Its contract is a proposal, and [says so](analysis/integrations/buildings.md#що-тут-справжнє).

## Read it

The analysis is in Ukrainian, the language of those who have to agree with it. [Its index](analysis/README.md) leads
through all of it. A shorter way:

| To see | Open |
|---|---|
| what people say, and where two of them cannot both be right | [an interview](analysis/interviews/2-programme-specialist.md), [the questions](analysis/questions.md) |
| what became of it | [requirements](analysis/requirements/functional.md), [rules](analysis/requirements/rules.md) |
| the work as it is and as it will be | [processes](analysis/processes/README.md) |
| how two state registers are asked, and what happens when they are silent | [ЄДР over SOAP](analysis/integrations/edr.md), [buildings over REST](analysis/integrations/buildings.md) |
| why letters go through a queue, and what if a program dies on their way | [letters](analysis/integrations/letters.md), [the contract of the events](analysis/integrations/letters.asyncapi.yaml) |
| what other programs may rely on | [the contract of the API](analysis/api/v2.openapi.yaml), [its rules](analysis/api/README.md) |
| what whoever is on duty does at three in the morning | [one page](analysis/duty.md) |
| whether all of it was done | [traceability](analysis/traceability.md) |

## Try it

You need Docker 25 with Compose 2.24, or newer ones, `make`, 2 GB of free memory and 4 GB on the disk.

```bash
make demo
```

The first time it builds the images, which takes a few minutes. Then 13 scenarios go through the service, and every
criterion they prove is printed:

```
«Вежа»: ЄДР не працює
  ✓ AC-05.1 Заяву зареєстровано без ЄДР
  ✓ AC-05.3 Заява чекає на реєстр, а не на заявника
  ✓ AC-N08.1 За однією адресою видно, хто із сусідів мовчить і відколи
  ✓ AC-N08.2 Поруч номер запиту й помилка: з ними дзвонять черговому Мін'юсту
  ✓ AC-N08.1 ЄДР відповідає
  ✓ AC-05.2 Систему ніхто не просив: вона запитала ще раз
  ✓ AC-05.4 Мовчання реєстру не стало зауваженням «не знайдено»
  ✓ AC-20.3 Громада не внесла поверхів до реєстру будівель
  ✓ AC-06.1 16 поверхів, межа 900 000 грн
```

At the end it says where to find the page in the picture, how to sign in, and where to read the letters.

```bash
make drill
```

The drill takes two minutes. It silences a register, kills the service in the middle of a question and starts it again:
the application has to arrive, and once. Then it stops the database under the running service. At last it takes away the
mail server, the letters service and the broker while letters are on their way, and these have to arrive, too.

To call the API by hand, import the two files from [postman](postman) into Postman. `make down` stops everything and
keeps the data.

## How it works

1. **The diagram is the program.** The engine runs [to-be.bpmn](analysis/processes/to-be.bpmn) and three [decision
   tables](analysis/requirements/rules.md) as they are. To change the way of an application means to change the diagram.
2. **The contract comes before the code.** The part of the service that meets HTTP is generated from it, so what the
   service does not follow does not compile. The events between the two services have a contract, too.
3. **An application is accepted even when a state register is down.** Its process waits and asks again: ЄДР for as long
   as it takes, the register of buildings for a day, because a person can look up the floors. An answer that makes no
   sense never becomes "not found".
4. **A letter waits, but does not get lost.** It is written together with the message that it repeats, and each step of
   its way is noted before the next one. The mail server, the broker or either service may be away.
5. **The system compares and counts, people decide.** One reviews, another one confirms, and nobody is refused before
   they could explain.
6. **The documents are checked like code.** `make check` fails when nobody has proved a criterion, when a picture is
   older than its model, or when a link leads nowhere.

[ARCHITECTURE.md](ARCHITECTURE.md) says what must never happen, what happens when each part fails, and what every
decision costs.

## What was measured

On a machine with four processors and 16 GB.

| Question | Result |
|---|---|
| How much of version 0.2 is proved? | 81 criteria of 81, by 561 tests and 163 checks in the scenarios |
| What does it cost to kill the service while it asks a register? | The application is with a specialist 33 s after the start, and nothing in its history doubles |
| What if the mail server, the broker and the letters service are all away? | Applications go on. Once the three are back, the waiting letters arrive within a minute, one copy each |
| What if the database freezes? | A request that waits for it ends after 30 s, a new one after 5 s. The service goes on when the database does |
| Do the applications of version 0.1 survive the update? | All of them. One waited at each step of the process, and each went on from there |
| Would the tests notice a mistake in the rules about terms, money and names? | They notice all 26 deliberate ones |
| How long does it take? | The stand starts in about 20 s, the scenarios take a minute, and `make check` about five and a half minutes |
| How much memory? | 820 to 870 MB for all six containers after the scenarios: the service 400, the letters service 180, the database 120, the broker 90 |

## What has not run

- **Trembita and the registers.** The messages to ЄДР follow published documents, not the current WSDL, which the owner
  of the register gives only with a contract. What has to be compared first is written down
  [for ЄДР](analysis/integrations/edr.md#що-перевірити-перед-підключенням) and
  [for buildings](analysis/integrations/buildings.md#що-перевірити-перед-підключенням).
- **A real mail server.** On the stand letters end in a mailbox that everybody can read. How the region's server treats
  them is [still to be asked](analysis/integrations/letters.md#що-перевірити-перед-підключенням).
- **A real sign-in.** On the stand anybody signs in as anybody, and all ports are on 127.0.0.1 for that reason. The
  state sign-in and the electronic signature come in 0.4.
- **Two thousand applications in an hour.** The requirement is there, the test of it comes in 1.0.
- **A lawyer's eye.** The articles of the laws have to be compared with the texts in force before anybody relies on
  them.

[The plan](analysis/vision.md#що-входить-і-коли) says what comes in which version, and [the changelog](CHANGELOG.md)
what has come.

## Working on it

You need JDK 21 and Docker.

```bash
make check
```

It does what the pipeline does. `make` lists the other commands.

| Folder | Holds |
|---|---|
| `analysis` | the interviews, the models, the requirements, the contracts, the exchanges with the neighbours |
| `service` | the service: Java 21, Spring Boot, the process engine Operaton, PostgreSQL |
| `letters` | the letters service: takes them from RabbitMQ to the mail server |
| `broker` | what both need to speak to RabbitMQ |
| `registers` | the simulator of both state registers, which can also be broken, silent, or wrong |
| `testkit` | the database, the broker and the processes that the tests start |
| `postman` | the collection with the scenarios |
| `tools` | what checks the documents, draws the pictures and writes the traceability page |
| `scripts`, `deploy` | passwords for the stand, the drill, the roles of the database, the queues of the broker |

MIT licence, see [LICENSE](LICENSE).
