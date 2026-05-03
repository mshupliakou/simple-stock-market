# Simplified Stock Market Simulator (Java)

This is a Highly Available (HA) simulated stock exchange service implemented in **Java 21** with **Spring Boot** and **Redis**.

## Architecture & HA Strategy
- **Shared State (Redis):** All state regarding bank stock, user wallets, and audit logs is stored in a centralized Redis instance. Instances of the API application remain strictly stateless.
- **Load Balancing (Nginx):** Incoming REST requests are distributed across 3 replicas of the API via an Nginx reverse proxy.
- **High Availability:** The `docker-compose.yml` uses the `deploy.replicas` directive to run 3 instances of the Java application. If a `POST /chaos` kills one container, Nginx quickly detects the failed connection and reroutes traffic to the surviving containers, ensuring continuous uptime.
- **Atomicity:** `buy` and `sell` endpoints use Redis Lua scripts to execute operations atomically. This eliminates race conditions during concurrent requests across multiple nodes.

## Prerequisites
- Docker & Docker Compose
- Supported on all OS (Windows, Linux, macOS) on both arm64 and x64.
- *No local Java or Maven installation is required!*

## How to Run

Provide the desired port as an argument:

**Linux / macOS:**
```bash
./start.sh 9999
```
**Windows:**
```bash
./start.bat 9999