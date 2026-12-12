# Arquitectura del backend

**Arquitectura hexagonal (puertos y adaptadores)** organizada por capas.

```
src/main/java/com/parking
├── ParkingApplication.java
├── domain/                         Núcleo: reglas de negocio. Java puro (+ anotaciones JPA)
│   ├── entity/                     User, ParkingSpace, VehicleEntry, LicensePlate, Occupancy, AuditEntry, enums...
│   └── exception/                  BusinessRuleException (409), ResourceNotFoundException (404) y sus hijas
├── application/                    Casos de uso. No conoce HTTP, Spring Security ni JWT
│   ├── port/
│   │   ├── in/                     Puertos de entrada: *UseCase (interfaces) y *Command
│   │   └── out/                    Puertos de salida: *Port (interfaces)
│   └── usecase/                    Implementaciones: UserService, AuthService, SpaceService, EntryService, BackupService, AuditService
└── infrastructure/                 Adaptadores y detalles técnicos
    ├── adapter/
    │   ├── in/rest/                Adaptador de entrada HTTP
    │   │   ├── controller/         AuthController, UserController, SpaceController, EntryController, BackupController, AuditLogController
    │   │   ├── dto/                Records de entrada/salida con validaciones (@Valid)
    │   │   ├── exception/          ApiError, GlobalExceptionHandler
    │   │   └── mapper/             DTO ↔ comando / dominio
    │   └── out/                    Adaptadores de salida (implementan los *Port)
    │       ├── persistence/        Spring Data JPA
    │       ├── notification/       Tiempo real con Server-Sent Events
    │       ├── barrier/            Barrera de ingreso (simulada)
    │       └── ocr/                Reconocimiento de placas (Plate Recognizer API)
    ├── config/                     Beans y @ConfigurationProperties
    ├── security/                   Spring Security, JWT, BCrypt
    └── utils/constants/            ApiRoutes, SecurityConstants
```

## Flujo de una petición

```
HTTP ─► controller ─► mapper ─► *UseCase (port/in) ─► usecase/*Service ─► domain
                                                            │
                                                            └─► *Port (port/out) ◄── adapter/out, security
```

Ejemplo, `PATCH /spaces/{id}/status`:
1. `SpaceController` valida el `UpdateSpaceStatusRequest` y llama a `ChangeSpaceStatusUseCase`.
2. `SpaceService` carga el espacio por `SpaceRepositoryPort`, aplica la regla `parkingSpace.occupy()` del dominio,
   calcula la ocupación (`OccupancyReport`) y avisa por `EntryBarrierPort` y `OccupancyNotifierPort`.
3. `SpacePersistenceAdapter`, `SimulatedEntryBarrierAdapter` y `SseOccupancyNotifierAdapter` hacen el trabajo técnico.
4. `SpaceRestMapper` convierte el resultado en `SpaceResponse`.

## Reglas de dependencias

| Capa | Puede usar | No puede usar |
|---|---|---|
| `domain` | Java, JPA, Lombok | `application`, `infrastructure`, Spring |
| `application` | `domain`, Lombok, Spring solo para `@Service` y `@Transactional` | `infrastructure`, HTTP, Spring Security, JWT, resto de Spring (Spring Boot, eventos...) |
| `infrastructure` | todo | — |

Además:
- Los controllers usan **solo puertos de entrada** (`*UseCase`), nunca `usecase/*Service` ni repositorios.
- Los puertos de entrada (`*UseCase`) y de salida (`*Port`) son interfaces.
- El usuario autenticado llega a los controllers con `@AuthenticationPrincipal`.

**Estas reglas se verifican automáticamente** en `HexagonalArchitectureTest` (ArchUnit): si alguien las rompe,
el build falla.

### Concesiones prácticas

Un hexagonal purista deja `domain` y `application` en Java puro. Aquí se aceptan dos excepciones, ambas
limitadas y verificadas por ArchUnit:

1. **Anotaciones JPA en `domain/entity`** (`User`, `ParkingSpace`, `VehicleEntry`): evita duplicar cada entidad
   con su versión de persistencia más un mapper. Consecuencia: los objetos que reciben los mappers REST son los
   mismos que guarda JPA.
2. **`@Service` y `@Transactional` en `application/usecase`**: evita declarar cada caso de uso como `@Bean` en
   `infrastructure/config` y gestionar las transacciones a mano. No afecta a los tests unitarios: `UserServiceTest`
   crea el servicio con `new` y adaptadores en memoria. Ninguna otra parte de Spring entra en `application`; lo
   que depende del ciclo de vida de la aplicación (arranque, eventos) vive en `infrastructure/config` y llama al
   caso de uso por su puerto de entrada. Ejemplo: `EntryBarrierInitializer` → `SynchronizeEntryBarrierUseCase`.

## Inventario por funcionalidad

| Funcionalidad | Puertos de entrada | Caso de uso | Puertos de salida | Adaptadores |
|---|---|---|---|---|
| Login (RF-40..42) | `LoginUseCase` | `AuthService` | `CredentialsAuthenticatorPort`, `AccessTokenIssuerPort` | `SpringSecurityCredentialsAuthenticator`, `JwtTokenService`, `AuthController` |
| Cuentas (RF-43..45) | `CreateUserUseCase`, `UpdateUserUseCase`, `ChangeUserStatusUseCase`, `FindUsersUseCase` | `UserService` | `UserRepositoryPort`, `PasswordHasherPort` | `UserPersistenceAdapter`, `BCryptPasswordHasher`, `UserController` |
| Espacios (RF-16..22) | `FindSpacesUseCase`, `ChangeSpaceStatusUseCase`, `SpaceAllocationUseCase`, `SynchronizeEntryBarrierUseCase` | `SpaceService` | `SpaceRepositoryPort`, `OccupancyNotifierPort`, `EntryBarrierPort` | `SpacePersistenceAdapter`, `SseOccupancyNotifierAdapter`, `SimulatedEntryBarrierAdapter`, `SpaceController`, `EntryBarrierInitializer` |
| Ingresos y salidas (Sprint 3: RF-01..11) | `RecognizePlateUseCase`, `RegisterEntryUseCase`, `RegisterExitUseCase`, `FindEntriesUseCase` | `EntryService` (usa `SpaceAllocationUseCase`) | `PlateRecognitionPort`, `VehicleEntryRepositoryPort` | `PlateRecognizerAdapter`, `VehicleEntryPersistenceAdapter`, `EntryController` |
| Tarifas y cobro (Sprint 4: RF-25..30) | `FindTariffUseCase`, `RegisterPaymentUseCase` (y `RegisterExitUseCase`, que calcula el cobro) | `TariffService`, `PaymentService`, `EntryService` | `TariffRepositoryPort`, `PaymentRepositoryPort` | `TariffPersistenceAdapter`, `PaymentPersistenceAdapter`, `TariffController`, `PaymentController` |
| Copias de seguridad (RF-54, RF-55) | `DatabaseBackupUseCase` | `BackupService` | `DatabaseBackupPort` | `PgDumpBackupAdapter`, `BackupController` |
| Auditoría | `RecordAuditEventUseCase`, `FindAuditLogUseCase` | `AuditService` (lo usan todos los servicios que cambian datos) | `AuditLogRepositoryPort`, `CurrentActorPort` | `AuditLogPersistenceAdapter`, `SecurityContextCurrentActorAdapter`, `AuditLogController` |

### Ingresos y salidas (Sprint 3)

- **El OCR solo propone.** `POST /entries/recognize` no guarda nada: el operario confirma o corrige la placa y
  `POST /entries` registra el ingreso. Si el OCR falla responde 422 y el operario escribe la placa (RF-03).
- **`LicensePlate`** (dominio) normaliza (`abc-123` → `ABC123`), infiere el tipo por el formato colombiano
  (carro `ABC123`, moto `ABC12D`) y corrige los errores típicos del OCR por posición (O/0, I/1, B/8, S/5, Z/2).
- **Asignación de plaza:** `EntryService` pide la plaza a `SpaceAllocationUseCase` (implementado por `SpaceService`),
  así el tiempo real, las alertas y la barrera son los mismos que con el `PATCH` manual.
- **Concurrencia:** `SpaceRepositoryPort.lockFirstAvailable` bloquea (`SELECT ... FOR UPDATE`) todas las plazas
  del tipo en orden de código. Bloquear solo "la primera libre" con `LIMIT 1` no sirve: la transacción que espera
  la encuentra ocupada y no recibe ninguna, aunque haya otras libres.
- **Una placa, un ingreso activo:** se valida en `EntryService` y, por si dos peticiones llegan a la vez, con la
  columna `vehicle_entries.active_plate` (`UNIQUE`; vale la placa mientras el ingreso está activo y `NULL` después).
- **Cambiar de motor OCR:** escribir otro adaptador de `PlateRecognitionPort` (por ejemplo un microservicio Python
  con PaddleOCR) y retirar `@Component` de `PlateRecognizerAdapter` o elegir uno con `@Profile`.

### Tarifas y cobro (Sprint 4)

Contrato para el frontend: [API-COBROS.md](API-COBROS.md). Migración V7.

- **`Tariff`** (dominio, sin JPA) reúne las tarifas (`Rate`), la configuración (`TariffSettings`: horario nocturno,
  mínima y zona horaria) y los festivos (`Holiday`). `TariffPersistenceAdapter` la arma desde las tablas `rates`,
  `tariff_settings` (una sola fila) y `holidays`.
- **Reglas acordadas:** hora o fracción; la tarifa se elige por la hora de salida en la zona de la tarifa
  (festivo, si no nocturna, si no normal) y se aplica a toda la estadía; si el total es menor que la mínima, se
  cobra la mínima. Todo está en `Tariff.charge` y se prueba en `TariffTest`.
- **El cobro se calcula en la salida** (`VehicleEntry.close(exitTime, tariff)`) y se guarda en el ingreso
  (`Charge`, embebido en `vehicle_entries`). Si las tarifas cambian después, los cobros ya calculados no cambian.
- **Pago:** `Payment` toma el monto del cobro: el operario no lo escribe. Un pago válido por ingreso, validado en
  `PaymentService` y con `UNIQUE (active_entry_id)` para dos pagos simultáneos (ver Sprint 5).
- **Estado de pago en `EntryResponse`** (`PaymentStatus.of`): `NO_CHARGE` sin cobro, `PENDING` o `PAID`. Solo el
  historial consulta pagos, los de toda la página en una consulta (`EntryHistoryPage.withPayments`); un ingreso
  activo, recién registrado o recién cerrado no puede estar pagado, así que no consulta nada.
- Montos en pesos enteros (`BIGINT`).
- **Configuración (RF-35 a RF-39, Sprint 5):** `ConfigureTariffUseCase`, implementado por `TariffService`, solo para
  `ADMIN`. Cambia las entidades (`Rate.changeHourlyRate`, `TariffSettings.changeNightRange` y `changeMinimumCharge`,
  `Holiday`) y audita los valores antes y después con `AuditEvent.changes`.

### Reportes (Sprint 5, RF-48 a RF-50)

Contrato para el frontend: [API-REPORTES.md](API-REPORTES.md).

- `GenerateReportUseCase`, implementado por `ReportService` (solo lectura), carga los datos con consultas por rango
  (`PaymentRepositoryPort.findPaidBetween`, `VehicleEntryRepositoryPort.findEnteredBetween` y
  `findParkedBetween`) y **los cálculos viven en el dominio**, en `com.parking.domain.report`: `ReportPeriod`
  (días locales, validación del período), `IncomeReport`, `VehiclesReport` y `OccupancyReport`, todos con un
  `of(...)` puro y probado de punta a punta.
- La ocupación (RF-50) corta el período en horas locales hasta el momento del reporte y suma los segundos que cada
  vehículo estuvo estacionado en cada hora; el pico diario se calcula con un barrido de entradas y salidas.
- `ReportController` devuelve los registros del dominio tal cual: son valores inmutables de solo lectura, sin
  entidades JPA, pensados para mostrarse; un DTO solo los copiaría.
- **Exportar (RF-51, RF-52)** es presentación, como el JSON, así que vive en el adaptador REST
  (`infrastructure/adapter/in/rest/export`): `ReportDocuments` convierte cada reporte en un `ReportDocument` neutro
  (título, período, resumen y tablas de `ReportCell` con tipo), y `PdfReportWriter` (OpenPDF) y `ExcelReportWriter`
  (Apache POI) escriben cualquier documento. Agregar un reporte solo pide su conversión; agregar un formato, un
  escritor.

### Cierre de turno (Sprint 5, RF-53)

Contrato para el frontend: [API-TURNOS.md](API-TURNOS.md). Migración V10.

- **Sin "abrir turno":** el turno activo de un usuario son sus movimientos **después de su cierre anterior y hasta
  ahora** (`(anterior, ahora]`); el primero empieza en su primer movimiento. Así ningún movimiento queda fuera de un
  turno ni cuenta en dos.
- Movimientos: ingresos (`registered_by_id`), salidas (`exit_registered_by_id`, nueva en V10: `registerExit` recibe
  ahora el operario) y pagos (`payments.registered_by_id`).
- `ShiftSummary` (en `com.parking.domain.shift`) calcula el turno; `ShiftClosure` (tabla `shift_closures`) guarda
  **una foto de los totales** al cerrar, con el efectivo contado y las observaciones. El detalle de un cierre se
  vuelve a leer, así que un pago anulado después aparece anulado sin cambiar los totales.
- `UNIQUE (operator_id, started_at)` impide cerrar el mismo turno dos veces a la vez (409).
- El cierre se exporta a PDF y Excel con las mismas piezas que los reportes (`ReportDocuments.shiftClosure` y
  `ReportFileResponder`).

### Pagos: comprobante, anulación y liberación de la plaza (Sprint 5)

Contrato para el frontend: [API-PAGOS.md](API-PAGOS.md). Migraciones V8 (SQL) y V9 (Java).

- **La plaza se libera al pagar (RF-34):** la salida marca la plaza `awaitingPayment`
  (`SpaceAllocationUseCase.awaitPayment`, publicado por SSE); `PaymentService` llama a
  `SpaceAllocationUseCase.releaseHeldBy(entry)`, que la libera solo si sigue ocupada por esa estadía
  (`ParkingSpace.isHeldBy`: misma placa y misma hora de ingreso). Así, pagar tarde o volver a pagar tras una
  anulación nunca libera la plaza de otro vehículo. Si el vehículo se fue sin pagar, `ParkingSpace.release`
  permite liberar a mano una plaza `awaitingPayment`.
- **Anulación (RF-32, RF-33):** `Payment.voidBy` marca el pago (`voided_at`, `voided_by_id`, `void_reason`) y no lo
  borra. "Un pago válido por ingreso" se garantiza con `active_entry_id` (igual a `entry_id` mientras es válido y
  `NULL` al anularse, con `UNIQUE`: el mismo truco que `active_plate`). El historial y `PaymentStatus` solo miran
  pagos válidos. La auditoría guarda el pago anulado y el motivo (`PAYMENT_VOIDED`).
- **V9 es una migración Java** (`V9__DropPaymentsEntryIdUniqueConstraint`, un bean que Spring Boot entrega a Flyway):
  quita el `UNIQUE` de `entry_id`, cuyo nombre lo genera la base de datos, buscándolo en `information_schema`.
  Vuelve a crear la clave foránea porque en H2 compartía el índice único. Si se ejecuta Flyway fuera de Spring
  (CLI), hay que incluir esta clase.
- **Comprobante (RF-31):** `GET /payments/{id}/receipt` lo arma `BillingRestMapper.toReceipt` desde el pago y su
  ingreso; el número es `RC-` y el id con seis dígitos.
- **Cancelar un ingreso:** `EntryStatus.CANCELLED`, sin cobro, libera la plaza de inmediato. Los operarios tienen
  `CancelEntryUseCase.OPERATOR_CANCELLATION_WINDOW` (15 minutos); los administradores, sin límite. Se audita con
  el motivo (`VEHICLE_ENTRY_CANCELLED`). Reemplaza "registrar la salida y volver a ingresar" para corregir una
  placa mal leída, que con el RF-34 dejaría la plaza ocupada.

### Auditoría

Tabla `audit_log` (migración V6): quién hizo qué, sobre qué registro y cuándo. Se consulta con `GET /audit-log`
(solo ADMIN), con filtros opcionales `action`, `entityType`, `entityId`, `actorId`, `from`, `to` y paginación.

| Acción | Registro | Quién hace la acción |
|---|---|---|
| `LOGIN_SUCCEEDED` | `USER` | la cuenta que inicia sesión |
| `LOGIN_FAILED` | ninguno | sin `actorId`: solo el correo intentado; el motivo va en `new_value` |
| `USER_CREATED`, `USER_UPDATED`, `USER_STATUS_CHANGED` | `USER` | el administrador |
| `SPACE_STATUS_CHANGED` (solo cambios manuales) | `PARKING_SPACE` | usuario autenticado |
| `VEHICLE_ENTRY_REGISTERED`, `VEHICLE_EXIT_REGISTERED` | `VEHICLE_ENTRY` | el operario |
| `PAYMENT_REGISTERED` | `PAYMENT` | el operario |
| `BACKUP_CREATED`, `BACKUP_DOWNLOADED`, `BACKUP_RESTORED` | `BACKUP` (nombre del archivo) | el administrador |

- **Cómo se registra:** cada servicio llama a `RecordAuditEventUseCase.record(...)` después de un cambio exitoso,
  dentro de su transacción: si el cambio se deshace, su registro también. Las operaciones rechazadas no se
  registran (salvo los logins fallidos).
- **Quién:** `CurrentActorPort` da la cuenta de la petición, así los casos de uso no la reciben en cada llamada.
  El login y los ingresos indican el actor de forma explícita (`AuditEvent.by(...)`).
- **Valores:** `old_value` y `new_value` con el formato `campo=valor; campo=valor`. En `USER_UPDATED` solo los
  campos que cambiaron. **Nunca se guardan contraseñas ni sus hashes**: solo `passwordChanged=true`.
- **Solo se agrega:** `AuditEntry` no tiene métodos para modificarse, sus columnas son `updatable = false` y ni el
  puerto ni el repositorio exponen actualizar o borrar. `actor_id` no tiene clave foránea: el registro no depende
  de que la cuenta siga existiendo, y `actor_email` guarda una copia del correo.
- **Restaurar una copia** reemplaza también `audit_log`: se pierden los registros posteriores a la copia.
  `BACKUP_RESTORED` se escribe después de restaurar, como primer registro del log restaurado.

Para auditar un caso de uso nuevo: agregar la acción a `AuditAction` (y el tipo a `AuditEntityType` si hace
falta) e inyectar `RecordAuditEventUseCase` en el servicio.

## Cómo agregar un caso de uso

Ejemplo real: `EntryService` (Sprint 3).

1. **Dominio:** entidades en `domain/entity` con las reglas como métodos (`VehicleEntry.close`, `LicensePlate.of`);
   excepciones en `domain/exception` extendiendo `BusinessRuleException` (409), `ResourceNotFoundException` (404)
   o `FieldValidationException` (400 con `fieldErrors`).
2. **Puerto de entrada:** `application/port/in/RegisterEntryUseCase` + `RegisterEntryCommand`.
3. **Puertos de salida:** lo que necesita del exterior, en `application/port/out/`:
   `PlateRecognitionPort`, `VehicleEntryRepositoryPort`...
4. **Caso de uso:** `application/usecase/EntryService implements RegisterEntryUseCase`. Si necesita otro caso de
   uso, lo usa por su puerto de entrada (`SpaceAllocationUseCase`), nunca por la clase `*Service`.
5. **Adaptadores:** `adapter/in/rest` (controller, DTOs, mapper) y `adapter/out` (persistencia, servicios externos;
   para el hardware uno simulado y uno real seleccionados con `@Profile`).
6. **Migración Flyway** si hay tablas nuevas.
7. **Tests:** unitarios del dominio, del caso de uso con adaptadores en memoria (ver `UserServiceTest`) y una
   clase de aceptación con un `@Nested` por RF. Los servicios externos se reemplazan con `@MockitoBean`.

## Convenciones

| Tema | Regla |
|---|---|
| Idioma del código | Inglés: paquetes, clases, métodos, variables, columnas de BD y campos JSON. |
| Mensajes al usuario | Español: los muestra el frontend (`message` y `fieldErrors` de `ApiError`). |
| Nombres | `*UseCase` (puerto de entrada), `*Command` (datos de entrada), `*Service` (caso de uso), `*Port` (puerto de salida), `*Adapter` (adaptador de salida), `*Request`/`*Response` (DTO), `*RestMapper`. |
| Rutas REST | En `ApiRoutes`. Sustantivos en plural e inglés: `/users`, `/spaces/{spaceId}/status`. |
| Errores | Excepciones del dominio; `GlobalExceptionHandler` las traduce. Nunca construir respuestas de error a mano. |
| Configuración | `@ConfigurationProperties` con records en `infrastructure/config`, no `@Value` repartidos. Secretos en `.env`. |
| Inyección | Por constructor (`@RequiredArgsConstructor`), campos `final`. |
| Seguridad | Endpoints protegidos por defecto (públicos en `SecurityConstants.PUBLIC_ENDPOINTS`). Rol con `@PreAuthorize("hasRole('ADMIN')")`. |

## Base de datos: Flyway

El esquema lo controla **Flyway**; Hibernate solo lo valida (`ddl-auto: validate`).

- Toda entidad o columna nueva necesita su migración en `src/main/resources/db/migration` (`V4__...`).
  **Sin migración la app no arranca.**
- Nunca se edita una migración ya aplicada: se crea una nueva.
- El SQL debe funcionar en PostgreSQL y en H2 (modo PostgreSQL), que es la base de los tests.

## Tests

La carpeta `src/test` replica los paquetes de `src/main`.

| Tipo | Clases | Velocidad |
|---|---|---|
| Arquitectura | `HexagonalArchitectureTest` (9 reglas de dependencias) | ms |
| Dominio | `domain/entity/*Test` (incluye `LicensePlateTest`: normalización, formatos y corrección del OCR; `TariffTest`: reglas del cobro) | ms |
| Casos de uso | `application/usecase/UserServiceTest`, `AuthServiceTest` (adaptadores en memoria, sin Spring; incluyen lo que se audita) | ms |
| Aceptación | `SprintOneAcceptanceTest` (RF-40..45), `SprintTwoAcceptanceTest` (RF-16..22), `SprintThreeAcceptanceTest` (RF-01..11, OCR simulado con `@MockitoBean`, incluye una prueba de concurrencia), `SprintFourAcceptanceTest` (RF-25..30, reloj simulado con `@MockitoBean Clock`), `SprintFiveAcceptanceTest` (RF-31..39, RF-46..53 y cancelación de ingresos; lee los PDF y Excel generados; restaura la tarifa en `@AfterEach`), `BackupAcceptanceTest` (RF-54, RF-55), `AuditLogAcceptanceTest`: API real con MockMvc | s |
| Migraciones | `infrastructure/adapter/out/persistence/UsersSchemaMigrationTest`, `VehicleEntriesSchemaMigrationTest` | s |

> En Windows, si `mvn clean` no logra borrar `target/` (la extensión Java de VS Code bloquea archivos),
> pueden quedar `.class` de paquetes eliminados y Spring falla con `ConflictingBeanDefinitionException`.
> Solución: cerrar el IDE o borrar `target/classes`.
> Lo mismo si los tests fallan con `ClassFormatError` o `Unresolved compilation problem`: el IDE compiló sobre
> `target/classes` mientras se editaba un archivo. Borrar los archivos de `target/` y volver a ejecutar.
