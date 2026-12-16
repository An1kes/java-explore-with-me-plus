# ExploreWithMe (EWM) — Cloud Microservices Architecture

Дипломный проект по переводу монолитного приложения ExploreWithMe в облачную микросервисную архитектуру.

---

## Архитектура системы

### 1. Инфраструктурные сервисы (`infra/`)
* **Discovery Server (Netflix Eureka)** — служба обнаружения сервисов (порт 8761). Все сервисы регистрируются динамически на случайных портах (`server.port: 0`).
* **Config Server (Spring Cloud Config)** — централизованное хранилище конфигураций сервисов (директория `classpath:/config`).
* **Gateway Server (Spring Cloud Gateway)** — единый API-шлюз (порт 8080), выполняющий маршрутизацию и балансировку нагрузки (`lb://`).

### 2. Бизнес-микросервисы (`core/`)
* **`user-service`** — управление пользователями (БД `user-db`, порт 6544).
    * Внешний API: `/admin/users/**`
    * Внутренний Feign API: `/internal/users/{userId}/exists`, `/internal/users/{userId}`
* **`request-service`** — управление заявками на участие в событиях (БД `request-db`, порт 6543).
    * Внешний API: `/users/{userId}/requests/**`
    * Внутренний Feign API: пакетное получение подтвержденных заявок `/internal/requests/confirmed-counts` (решение проблемы N+1), изменение статусов заявок.
* **`rating-service`** — дополнительная функциональность лайков и рейтингов событий (БД `rating-db`, порт 6545).
    * Внешний API: `/user/{userId}/event/{eventId}/like`, `/dislike`
    * Внутренний Feign API: `/internal/ratings`, `/internal/ratings/{eventId}`
* **`main-service` (Event Service)** — управление событиями, категориями и подборками (БД `ewm-db`, порт 6542).
    * Внешний API: `/events/**`, `/categories/**`, `/compilations/**`
    * Межсервисное взаимодействие: вызывает `user-service`, `request-service`, `rating-service` и `stats-server` через OpenFeign.

### 3. Сервис статистики (`stats/`)
* **`stats-server`** — сбор и предоставление статистики просмотров (БД `stats-db`, порт 5432).
* **`stats-client`** — клиент статистики с динамическим обнаружением через `DiscoveryClient` и отказоустойчивостью через `Spring Retry`.

---

## Отказоустойчивость (Resilience)
* При временной недоступности сервиса рейтингов `rating-service` или сервиса заявок `request-service` сервис событий возвращает значения по умолчанию (`0`), предотвращая сбой всей системы.