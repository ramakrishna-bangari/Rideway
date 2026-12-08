# RideWay

RideWay is a full-stack ride booking platform supporting Bikes, Autos, and Cabs, built with Java 25 Spring Boot microservices and a React frontend.

It uses Redis to locate nearby available drivers, Apache Kafka for event-driven communication across microservices, and WebSockets (STOMP) to deliver instant ride offers and trip updates.

---

## How It Works

1. A rider selects pickup and drop-off locations on the map, chooses a Bike, Auto, or Cab, and books a ride.
2. `dispatch-service` queries Redis to find nearby online drivers matching the requested vehicle type.
3. The nearest eligible driver receives a real-time ride offer with an alert via WebSocket.
4. Once the driver accepts, the ride and driver are locked so no other booking can take them.
5. Both rider and driver track live trip updates, verify the 4-digit start PIN, and complete payment via Cash or Razorpay.

---

## User Roles

- **Rider:** Books Bikes, Autos, or Cabs, checks estimated fares, tracks the assigned driver live on the map, shares the 4-digit start PIN, and pays via Cash or Razorpay.
- **Driver:** Switches between online and offline, receives live ride offers via WebSocket, accepts or rejects trips, verifies the rider PIN to start, and completes rides.
- **Admin:** Reviews and approves driver accounts, monitors rider and driver trip activity, and manages account access.

---

## The Microservices

Each backend service owns a single domain:

- `api-gateway` (`8080`): Single entry point that strips untrusted headers and routes requests to the appropriate service.
- `rideway-identity-service` (`8084`): Handles user and driver accounts, OTP verification via 2Factor, and JWT authentication.
- `rideway-ride-service` (`8082`): Creates rides, calculates road distance using OSRM, computes fares for Bike, Auto, and Cab, and manages trip status.
- `dispatch-service` (`8089`): Tracks live driver locations in Redis and matches nearby drivers with ride offers.
- `payment-service` (`8085`): Processes online Razorpay payments and cash collection records.
- `notification-service` (`8083`): Delivers real-time ride offers and trip updates over WebSockets.
- `rideway-eureka-server` (`8761`): Service registry enabling dynamic service-to-service discovery.
- `config-server` (`8888`): Loads centralized `.yml` configuration files from GitHub for each microservice.

---

## How Kafka Connects the Services

Services communicate asynchronously through Apache Kafka:

- When a ride is booked, `rideway-ride-service` saves the trip and publishes a `RIDE_REQUESTED` event.
- `dispatch-service` consumes the event, locks and reserves the nearest matching driver, and publishes `NEW_RIDE_OFFER`.
- `notification-service` consumes the offer and pushes it to the driver screen over WebSocket.
- When the driver accepts, `dispatch-service` confirms the assignment and publishes `RIDE_ASSIGNED` so `rideway-ride-service` updates the trip status.

---

## Tech Stack

### Frontend
- React
- Tailwind CSS
- Leaflet & React-Leaflet
- STOMP.js & SockJS
- Axios
- Lucide React

### Backend
- Java 25 and Spring Boot 4.1.2
- Spring Cloud Gateway 2025.1.4
- Spring Security (JWT & HttpOnly Cookies)
- Spring Data JPA
- Netflix Eureka Server
- Spring Cloud Config Server
- Lombok

### Database, Messaging, Testing & DevOps
- PostgreSQL (Neon Cloud)
- Redis (Upstash)
- Apache Kafka (Aiven / Docker)
- Razorpay Payment Gateway
- Cloudinary
- 2Factor.in SMS API
- JUnit 5 & Mockito
- Docker & Docker Compose
- GitHub Actions

---

## Running Locally

### Requirements
- Java 25
- Node.js 20+
- Docker Desktop
- PostgreSQL, Redis, and API keys for Razorpay, 2Factor.in, and Cloudinary

### Backend

Create a root `.env` file from `.env.example` and start the services in order:

1. `rideway-eureka-server` (`./mvnw spring-boot:run`)
2. `config-server` (`./mvnw spring-boot:run`)
3. `rideway-identity-service`, `rideway-ride-service`, `dispatch-service`, `payment-service`, `notification-service`
4. `api-gateway`

### Frontend (`rideway-frontend`)

Create `rideway-frontend/.env` using `rideway-frontend/.env.example` and run:

```bash
cd rideway-frontend
npm install
npm run dev
```

### Docker Compose

```bash
docker compose up --build
```

- **Frontend:** http://localhost:5173
- **API Gateway:** http://localhost:8080
- **Eureka Dashboard:** http://localhost:8761

---

## Tests

```bash
cd rideway-ride-service && ./mvnw test
cd dispatch-service && ./mvnw test
cd rideway-identity-service && ./mvnw test
cd payment-service && ./mvnw test
cd notification-service && ./mvnw test
cd api-gateway && ./mvnw test
cd config-server && ./mvnw test
cd rideway-eureka-server && ./mvnw test
```

```bash
cd rideway-frontend
npm run build
```
