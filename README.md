# FlashDrop: A Comparative Study of Concurrency Control in a Ticket Booking System

FlashDrop is a ticket booking application built to reproduce, observe and compare solutions to the *overselling problem*: the situation in which many customers compete for a small number of seats and the system sells the same seat more than once. It implements four interchangeable booking strategies, subjects them to simulated traffic, and displays the outcome in real time.

## Statement on the Use of Artificial Intelligence

Artificial intelligence was used in the production of this repository. The majority of the  source code, was written with an AI coding assistant. I believe that the future of tech and IT is ownership and responsibility more so than pure redundant implementation and AI transperacy is an absolute must going forward. The concept of the project was brought forward by me, the author, who also determined its scope, defined the test suite and directed its development step by step based on an architecture that I deemed was optimal for this type of project. Working as a software engineer every day I deal with concurency and multithreading issues, so I wanted to run a test, while showcasing my knowledge on software development. The role of the AI was confined to implementation, that is, to translating the specified behaviour into code. The running system was maunally tested and verified by me.

## Contents

1. [Introduction](#1-introduction)
2. [Approach](#2-approach)
3. [Technology Stack](#3-technology-stack)
4. [Running the Project](#4-running-the-project)
5. [Limitations](#5-limitations)
6. [Project Status](#6-project-status)

## 1. Introduction

When tickets for a popular event go on sale, a large number of requests arrive within a short period and all of them compete for the same limited stock. A straightforward implementation reads the number of available seats, checks that it is sufficient, and then writes the reduced number back. This is correct for one customer at a time, but not for several at once:

```mermaid
sequenceDiagram
  participant A as Customer A
  participant DB as Database
  participant B as Customer B
  A->>DB: read available seats
  DB-->>A: 1
  B->>DB: read available seats
  DB-->>B: 1
  A->>DB: book seat 50, set available to 0
  B->>DB: book seat 50, set available to 0
  Note over A,B: Both customers hold seat 50
```

Both customers read the same value before either has written, so both conclude that a seat is free. This is a *race condition*, and the lost write is known as a *lost update*. Enclosing the steps in a database transaction does not prevent it under PostgreSQL's default isolation level (*read committed*).

Several established techniques solve the problem, and each has a different cost. The project therefore addresses the following question: **how do common concurrency control strategies compare in correctness, throughput and latency when many customers compete for the same seats?**

## 2. Approach

### 2.1 Booking strategies

All strategies implement one interface, `LockingStrategy`, and are selected per request. The surrounding application is identical in every case.

| Strategy | Mechanism | Expected behaviour |
|---|---|---|
| **No locking** (`NONE`) | Read, check, write, without protection | Oversells; serves as the control case |
| **Optimistic locking** (`OPTIMISTIC`) | The write succeeds only if the event's version number is unchanged since it was read; otherwise the attempt is repeated after a short random delay, up to 10 attempts in total | Correct; contention appears as retries, and some customers may give up |
| **Pessimistic locking** (`PESSIMISTIC`) | The event row is locked when it is read, and other customers wait until the transaction ends | Correct; contention appears as waiting time |
| **Redis** (`REDIS`) | Free seats are held in memory in Redis and claimed atomically by a Lua script; the booking is then stored in PostgreSQL | Correct; customers are refused without using the database once seats run out |

### 2.2 Experimental design

- **Overselling is permitted by the schema.** The `bookings` table deliberately has no unique constraint on the seat number. Such a constraint would reject duplicates by itself and hide the behaviour under study. A production system should include one as a second line of defence.
- **The race window is widened.** Each strategy pauses for a configurable time (10 ms by default) while processing a booking. The pause stands in for the work a real system performs at that point and makes the race condition reproducible.
- **Traffic is real.** The simulator starts one virtual thread per customer, and each sends an actual HTTP request to the public booking endpoint. Customers arrive either all at once or evenly over a chosen period.
- **Runs start from the same state.** The event is reset before every simulation: all bookings are deleted and the seat count is kept.

### 2.3 Measurements

| Measure | Meaning |
|---|---|
| Booked | Requests that obtained seats (HTTP 201) |
| Sold out | Requests refused because too few seats remained (HTTP 409) |
| Gave up | Optimistic requests that used all their attempts (HTTP 503) |
| Failed | Requests that ended in any other way, such as a timeout |
| Retries | Repeated attempts under optimistic locking |
| Oversold | Seats sold beyond the capacity of the event |
| Requests/sec | Completed requests divided by elapsed time |
| Average and p95 latency | Mean response time, and the time within which 95% of requests completed |

### 2.4 Architecture

```mermaid
flowchart LR
  UI[Browser dashboard] -->|HTTP| APP[Spring Boot application]
  APP -->|live updates, SSE| UI
  SIM[Traffic simulator] -->|HTTP| APP
  APP --> PG[(PostgreSQL)]
  APP --> RD[(Redis)]
  APP -->|metrics, logs, traces| GF[Grafana stack]
```

The simulator is part of the application itself and is drawn separately for clarity. PostgreSQL holds the authoritative record of all bookings. The dashboard receives updates through server-sent events (SSE), so it does not need to poll for booking data.

The code is organised by feature under `src/main/java/knkproductions/booking_system`:

| Package | Responsibility |
|---|---|
| `event` | Events, seat map and reset |
| `booking` | Booking endpoint and the four strategies |
| `simulation` | Traffic simulator, measurements and live stream |
| `config` | Kafka health check and log export |

## 3. Technology Stack

| Area | Technology | Purpose |
|---|---|---|
| Language | Java 21 | Virtual threads for large numbers of simultaneous requests |
| Framework | Spring Boot 4.2 | Web layer, data access, transactions, scheduling |
| Database | PostgreSQL 17, Flyway | Persistent storage and schema migrations |
| In-memory store | Redis 8 | Atomic seat claims |
| Messaging | Apache Kafka 4.1 | Reserved for asynchronous processing; not yet used by the booking flow |
| Frontend | HTML, CSS, JavaScript | Dashboard, served by the application without a build step |
| Observability | OpenTelemetry, Grafana, Prometheus, Loki, Tempo | Metrics, logs and traces |
| Testing | JUnit, Testcontainers | Automated tests against real PostgreSQL and Redis instances |
| Environment | Docker Compose | Local infrastructure |

## 4. Running the Project

### 4.1 Prerequisites

- **Git**
- **JDK 21** or newer (check with `java -version`)
- **Docker** with Docker Compose v2 (check with `docker compose version`). Your user must be able to run `docker ps` without `sudo`.
- **About 6 GB of free disk space** for the container images and dependencies. The monitoring image alone takes almost 4 GB.

Maven is not required, because the repository includes the Maven wrapper.

The following ports must be free:

| Port | Used by |
|---|---|
| 8080 | Application |
| 5434 | PostgreSQL |
| 6380 | Redis |
| 9092 | Kafka |
| 3000 | Grafana |
| 4318 | Telemetry intake |

### 4.2 Installation

**Step 1. Clone the repository.**

```bash
git clone https://github.com/Soooosy/booking-system.git
cd booking-system
```

**Step 2. Start the infrastructure.** The first start downloads the images and may take several minutes. The command returns once every service is healthy.

```bash
docker compose up -d --wait
```

**Step 3. Start the application.** The database schema and a sample event with 50 seats are created automatically.

```bash
./mvnw spring-boot:run
```

On Windows, use `mvnw.cmd spring-boot:run`.

**Step 4. Open the dashboard** at <http://localhost:8080>. The PostgreSQL, Redis and Kafka indicators at the top of the page should be green.

### 4.3 A first experiment

1. Under **Stress test**, enter 500 concurrent users, 1 ticket each, arriving over 0 seconds.
2. Select **No locking** and press **Run simulation**. Seats shown in red have been sold more than once, and **Oversold** is greater than zero.
3. Select another strategy and run the simulation again. **Oversold** should remain at zero.
4. Compare the latency, retries and requests per second of each run.

The seat count can be changed with **Reset event**. A simulation accepts 1 to 2,000 users, 1 to 10 tickets each and an arrival period of 0 to 30 seconds; an event can have 1 to 1,000 seats.

### 4.4 Monitoring

Grafana runs at <http://localhost:3000> and requires no login.

- **Dashboard:** <http://localhost:3000/d/flashdrop> shows request rates, latency, database connections, memory and logs.
- **Logs:** open **Explore**, select **Loki**, and enter the query below. Each simulation writes one line when it starts and one summary line when it finishes.

  ```
  {service_name="booking-system"} |= "Simulation"
  ```

- **Traces:** open **Explore** and select **Tempo**. About one request in ten is traced.

### 4.5 Using the API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/events` | List events |
| `GET` | `/api/events/{id}` | Summary of one event |
| `GET` | `/api/events/{id}/seats` | State of every seat |
| `POST` | `/api/events/{id}/reset` | Delete all bookings and set the seat count |
| `POST` | `/api/bookings` | Book seats |
| `POST` | `/api/simulations` | Start a simulation |
| `GET` | `/api/simulations/current` | Measurements of the current or last simulation |
| `GET` | `/api/stream?eventId={id}` | Live updates (SSE) |

For example, to start a simulation and then read its results:

```bash
curl -X POST http://localhost:8080/api/simulations \
  -H 'Content-Type: application/json' \
  -d '{"eventId": 1, "users": 500, "qty": 1, "strategy": "NONE", "spreadSeconds": 0}'

curl http://localhost:8080/api/simulations/current
```

### 4.6 Configuration

The main experimental settings are in `src/main/resources/application.properties`:

| Setting | Default | Meaning |
|---|---|---|
| `booking.gap` | `10ms` | Pause during each booking |
| `booking.optimistic.max-attempts` | `10` | Attempts before an optimistic request gives up |

They can also be set for a single run:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--booking.gap=50ms"
```

### 4.7 Running the tests

```bash
./mvnw test
```

Docker must be running. The tests start their own PostgreSQL and Redis containers, so the infrastructure from step 2 is not needed and its data is not affected.

### 4.8 Stopping the project

Stop the application with `Ctrl+C`, then stop the infrastructure:

```bash
docker compose down
```

Adding `-v` also deletes the stored bookings and monitoring data.

### 4.9 Troubleshooting

| Symptom | Likely cause and remedy |
|---|---|
| `permission denied` for `docker.sock` | Your user cannot access Docker. On Linux, add it to the `docker` group, then log out and back in. |
| `port is already allocated` | Another program uses one of the ports in section 4.1. Stop it, or change the port in `compose.yaml` and, except for Grafana's port 3000, in `application.properties`. |
| `Failed to export` messages in the application log | The monitoring container is not running. The application still works; `docker compose up -d` restores it. |
| An indicator on the dashboard is red | Check the service with `docker compose ps` and `docker compose logs <service>`. |

## 5. Limitations

- **Shared resources.** The simulator, application and infrastructure run on one machine and compete for the same processor. Measurements are meaningful relative to each other, not as absolute performance figures.
- **Artificial delay.** The pause represents real work but influences the results. It also falls at different points: optimistic and pessimistic locking pause between reading and updating the event, whereas the Redis strategy pauses after the seats have been claimed and before the database row is updated.
- **Database connections.** The application uses the default pool of 10 connections, which limits how many bookings the database processes at once.
- **Recovery with Redis.** If the application stops after claiming a seat in Redis but before storing the booking, that seat stays unavailable to the Redis strategy until the event is reset.
- **One strategy at a time.** The Redis strategy is not designed to run at the same moment as the others on the same event.

## 6. Project Status

All four strategies, the simulator, the dashboard and the monitoring are complete. A systematic comparison based on large simulations is planned, and its results will be added to this document. Asynchronous booking through Kafka is not yet implemented, so the **Kafka lag** field on the dashboard remains empty.
