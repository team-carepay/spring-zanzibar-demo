# Spring Security goes to Zanzibar

In recent years, more and more companies adopt a new authorization framework
based on the Google Zanzibar Paper: a highly insightful document that details
Google's approach to scalable and efficient authorization.

While Spring Security provides support for performing Role Based Access Control (RBAC),
if you're running a multi-tenant system it is left to the developers to implement proper
Data Access Control. 

In this talk, we are going to explore the concepts of relation based authorization models.
We will show a hands-on example using Spring Security and SpiceDB, where we provide a way
how you can implement a scalable, flexible, efficient and reliable authorization model
for your Spring Boot applications.

## Technologies used

* Spring Boot
* Docker compose
* SpiceDB
* Kafka

## Getting started

Run `docker compose up -d` to start the supporting containers.

Then, run `./gradlew bootRun` to run the main Spring application. 

## Authorization approach

Access to data is authorized in the controllers (`@PreAuthorize` / `hasPermission`), where identifiers
supplied by the frontend are validated against SpiceDB. Once access to the data has been established,
no further checks are performed while resolving the GraphQL path: the batch mappings in `Loader`
(e.g. `Author.books`, `Book.author`) deliberately carry no `@PreAuthorize`.
