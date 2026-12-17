# Contrato API: tarifas y cobro (Sprint 4)

Para el equipo de frontend. Cubre RF-25 a RF-30 y el pago antes de la salida (RF-56). Las generalidades (base URL, token, fechas en UTC, formato de
errores) son las de [API-INGRESOS-SALIDAS.md](API-INGRESOS-SALIDAS.md).

- **Montos:** pesos colombianos enteros, sin decimales (`9000` es $9.000).
- **Pueden usarlo** `ADMIN` y `OPERATOR`.

## Flujo

```
GET /entries/vehicle-status/{plate} ──► muestra amountDue (RF-29) ──► el usuario paga ──► POST /payments (RF-30)
   ──► antes de 15 minutos: POST /entries/exit o POST /entries/exit/camera (libera la plaza y abre la barrera)
```

RF-56: **primero el pago y luego la salida**.

1. `GET /entries/vehicle-status/{plate}` dice lo que debe el vehículo ahora (`amountDue`).
2. El operario muestra el resumen y cobra. `POST /payments` registra el pago con el `id` del ingreso y el método.
   **El monto no se envía**: el backend cobra lo que se debe en ese momento.
3. El vehículo tiene **15 minutos** desde el pago para salir (`exitDeadline`). Si sale después, la salida responde
   409 y debe pagar el **tiempo adicional**: desde el pago hasta ese momento, por hora o fracción, a la tarifa vigente
   al final y **sin tarifa mínima**. Con ese pago tiene otros 15 minutos.
4. La salida cierra el ingreso, libera la plaza y abre la barrera de salida (simulada).

Los ingresos que salieron antes de RF-56 sin pagar conservan su cobro (`PENDING`) y se pagan igual con
`POST /payments`; ese pago libera la plaza que esperaba (RF-34): ver [API-PAGOS.md](API-PAGOS.md).

## Reglas del cobro

| Regla | Ejemplo |
|---|---|
| Cada hora empezada se cobra completa (hora o fracción) | 2 h 05 min = 3 horas |
| La tarifa se elige por la **hora del pago** (hora de Bogotá) y se aplica a toda la estadía | Entra 17:00, paga 19:30 → 3 horas a tarifa nocturna |
| Prioridad: festivo, luego nocturna, luego normal | Paga un 25 de diciembre a las 21:00 → festiva |
| Si el resultado es menor que la tarifa mínima, se cobra la mínima | Moto 20 min: 1 × 1.200 < 1.500 → 1.500 |
| RF-56: después de pagar hay 15 minutos para salir | Paga 10:05 → sale hasta las 10:20 |
| RF-56: el tiempo adicional va desde el pago, por hora o fracción, con la tarifa vigente al final y sin mínima | Carro paga 10:05 y sigue a las 10:21 → 1 × 3.000 |

Valores iniciales (el administrador los cambia desde el Sprint 5: ver [Configurar la tarifa](#configurar-la-tarifa-rf-35-a-rf-39-sprint-5)):

| | Normal | Nocturna (19:00 a 06:00) | Festiva |
|---|---|---|---|
| Carro | 3.000 / hora | 3.500 / hora | 4.000 / hora |
| Moto | 1.200 / hora | 1.500 / hora | 1.800 / hora |

Tarifa mínima: 1.500. Festivos: los de Colombia de 2026 y 2027.

---

## `GET /rates`: tarifa vigente (RF-27)

**200 OK**

```json
{
  "rates": [
    { "vehicleType": "CAR", "standard": 3000, "night": 3500, "holiday": 4000 },
    { "vehicleType": "MOTORCYCLE", "standard": 1200, "night": 1500, "holiday": 1800 }
  ],
  "nightStart": "19:00",
  "nightEnd": "06:00",
  "minimumCharge": 1500,
  "timeZone": "America/Bogota",
  "applicableNow": "STANDARD",
  "upcomingHolidays": [
    { "date": "2026-12-25", "name": "Navidad" },
    { "date": "2027-01-01", "name": "Año Nuevo" }
  ]
}
```

| Campo | Significado |
|---|---|
| `nightStart`, `nightEnd` | Horario nocturno en hora local; `nightEnd` es exclusivo y puede ser menor que `nightStart` (cruza la medianoche) |
| `applicableNow` | Tarifa que pagaría un vehículo que sale **ahora**: `STANDARD`, `NIGHT` o `HOLIDAY` |
| `upcomingHolidays` | Festivos desde hoy, en orden |

---

## Configurar la tarifa (RF-35 a RF-39, Sprint 5)

**Solo `ADMIN`** (403 para operarios). Todas las respuestas son **200 con el `TariffResponse` completo**, ya
actualizado (como `GET /rates`), salvo crear un festivo, que responde 201.

- Los cambios se aplican a los pagos desde ese momento. **Los cobros ya pagados no cambian**: el cobro se guarda con
  el pago.
- Cada cambio queda en la auditoría con los valores de antes y de después (solo los que cambiaron):
  `RATES_UPDATED`, `NIGHT_RANGE_UPDATED`, `MINIMUM_CHARGE_UPDATED` (`entityType: TARIFF`), `HOLIDAY_ADDED` y
  `HOLIDAY_REMOVED` (`entityType: HOLIDAY`, `entityId` es la fecha).

| Endpoint | RF | Body |
|---|---|---|
| `PUT /rates/CAR` | RF-35 | `{ "standard": 3000, "night": 3500, "holiday": 4000 }` |
| `PUT /rates/MOTORCYCLE` | RF-36 | igual |
| `PUT /rates/night-range` | RF-37 | `{ "nightStart": "19:00", "nightEnd": "06:00" }` |
| `PUT /rates/minimum-charge` | RF-39 | `{ "minimumCharge": 1500 }` |
| `POST /rates/holidays` | RF-38 | `{ "date": "2027-01-01", "name": "Año Nuevo" }` |
| `DELETE /rates/holidays/{date}` | RF-38 | — (`date`: `YYYY-MM-DD`) |

El valor de la tarifa nocturna (RF-37) y de la festiva (RF-38) de cada tipo se cambia con `PUT /rates/{tipo}`; el
rango de horas, con `night-range`; las fechas, con `holidays`. `upcomingHolidays` de `GET /rates` trae **todos** los
festivos desde hoy, así que sirve para listar los que se pueden borrar.

**Errores**

| Código | `fieldErrors` / `message` | Cuándo |
|---|---|---|
| 400 | `standard` / `night` / `holiday`: `La tarifa normal es obligatoria`, `... no puede ser negativa`, `... no puede superar $1.000.000` | Valor faltante, negativo o mayor que 1.000.000 |
| 400 | `nightStart` / `nightEnd`: `Usa el formato HH:mm, por ejemplo 19:00` | Hora mal escrita |
| 400 | `nightEnd`: `El horario nocturno debe terminar a una hora distinta de la de inicio` | Inicio y fin iguales |
| 400 | `minimumCharge`: `La tarifa mínima es obligatoria`, `... no puede ser negativa`, `... no puede superar $1.000.000` | |
| 400 | `date`: `La fecha es obligatoria`; `name`: `El nombre es obligatorio` | |
| 400 | `Valor inválido para el parámetro 'vehicleType'` | Tipo distinto de `CAR` o `MOTORCYCLE` |
| 404 | `La fecha no está configurada como festivo` | `DELETE` de una fecha que no es festivo |
| 409 | `El 2027-01-01 ya está configurado como festivo` | `POST` de una fecha repetida |

---

## `charge` en `EntryResponse`: resumen del cobro (RF-28, RF-29)

Es el cobro de la **estadía**, fijado al pagarla (RF-56). Viene en todas las respuestas con `EntryResponse`. Es
`null` mientras no ha pagado la estadía, en los ingresos cancelados y en los cerrados antes del Sprint 4. No incluye
el tiempo adicional: lo pagado en total es `amountPaid`. Lo que debe un vehículo dentro está en `amountDue` de
`GET /entries/vehicle-status/{plate}`, con la misma forma más `kind` (`STAY` o `EXTRA`) y el periodo
(`chargedFrom`, `chargedUntil`).

```json
"charge": {
  "rateType": "STANDARD",
  "hourlyRate": 3000,
  "billedHours": 3,
  "minimumApplied": false,
  "amount": 9000
}
```

| Campo | Significado |
|---|---|
| `rateType` | Tarifa aplicada: `STANDARD`, `NIGHT` o `HOLIDAY` |
| `hourlyRate` | Valor de cada hora o fracción |
| `billedHours` | Horas cobradas |
| `minimumApplied` | `true` si se cobró la tarifa mínima en vez de `hourlyRate × billedHours` |
| `amount` | **Total a pagar** |

Para el resumen en pantalla se usan además `plate`, `space.code` y `entryTime` del mismo `EntryResponse`.

---

## `paymentStatus` y `payment` en `EntryResponse`: estado del pago (RF-30)

Vienen en todas las respuestas con `EntryResponse`. Sirven para saber qué ingresos faltan por cobrar y retomar el
pago desde el historial.

| `paymentStatus` | Cuándo | `payment` |
|---|---|---|
| `NO_CHARGE` | `charge` es `null`: no ha pagado la estadía (sigue dentro), cancelado o salida anterior al Sprint 4 | `null` |
| `PENDING` | Salió con un cobro sin pagar (antes de RF-56, o se anuló su pago después de la salida): se puede llamar a `POST /payments` | `null` |
| `PAID` | Ya pagó la estadía | el último pago válido |

`POST /entries/exit` devuelve siempre `PAID` o `NO_CHARGE` (sin cobro), porque solo sale quien no debe nada.

```json
"charge": { "rateType": "STANDARD", "hourlyRate": 3000, "billedHours": 3, "minimumApplied": false, "amount": 9000 },
"paymentStatus": "PAID",
"payment": {
  "id": 7,
  "kind": "STAY",
  "amount": 9000,
  "method": "CASH",
  "paidAt": "2026-12-09T15:07:00Z",
  "registeredBy": { "id": 4, "name": "Operator" }
},
"amountPaid": 9000
```

`payment.kind` es `STAY` (la estadía) o `EXTRA` (tiempo adicional). `amountPaid` suma todos los pagos válidos.

---

## `POST /payments`: registrar el pago (RF-30)

**Request**

```json
{ "entryId": 15, "method": "CASH" }
```

- `entryId`: el `id` del ingreso (`entry.id` de `GET /entries/vehicle-status/{plate}`).
- `method`: `CASH` (efectivo), `CARD` (tarjeta) o `TRANSFER` (transferencia, Nequi, Daviplata...).

**201 Created**

```json
{
  "id": 7,
  "entryId": 15,
  "plate": "ABC123",
  "kind": "STAY",
  "chargedFrom": "2026-12-09T13:00:00Z",
  "chargedUntil": "2026-12-09T15:07:00Z",
  "amount": 9000,
  "method": "CASH",
  "paidAt": "2026-12-09T15:07:00Z",
  "exitDeadline": "2026-12-09T15:22:00Z",
  "registeredBy": { "id": 4, "name": "Operator" }
}
```

`chargedFrom` y `chargedUntil` son el periodo cobrado. `exitDeadline` es hasta cuándo puede salir (el pago más 15
minutos); es `null` si el pago se anuló o el vehículo ya salió.

**Errores**

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `entryId`: `El ingreso es obligatorio` | Falta `entryId` |
| 400 | `Error de validación en los datos enviados` | `method`: `El método de pago es obligatorio` | Falta `method` |
| 400 | `El cuerpo de la petición no es válido` | — | `method` desconocido o JSON mal formado |
| 404 | `El ingreso no existe` | — | `entryId` desconocido |
| 409 | `El cobro de este ingreso ya fue pagado` | — | No debe nada: pagó hace 15 minutos o menos, o ya salió y pagó (también si dos pagos llegan a la vez) |
| 409 | `Este ingreso no tiene cobro: fue cancelado o se cerró antes de que existieran las tarifas` | — | Ingreso cancelado, o cerrado antes del Sprint 4 |

Cada pago queda en la auditoría (`PAYMENT_REGISTERED`, con `kind` y el periodo). El pago de un ingreso que salió
antes de RF-56 libera la plaza que esperaba (RF-34). Desde el Sprint 5 la respuesta trae además `voided`,
`voidedAt`, `voidedBy` y `voidReason`: ver [API-PAGOS.md](API-PAGOS.md).

---

## Tipos TypeScript sugeridos

```ts
export type RateType = 'STANDARD' | 'NIGHT' | 'HOLIDAY';
export type PaymentMethod = 'CASH' | 'CARD' | 'TRANSFER';
export type PaymentStatus = 'NO_CHARGE' | 'PENDING' | 'PAID';
export type PaymentKind = 'STAY' | 'EXTRA';

/** `payment` en EntryResponse: el último pago válido. */
export interface EntryPayment {
  id: number;
  kind: PaymentKind;
  amount: number;
  method: PaymentMethod;
  paidAt: string;               // ISO-8601 UTC
  registeredBy: { id: number; name: string };
}

export interface TariffResponse {
  rates: { vehicleType: VehicleType; standard: number; night: number; holiday: number }[];
  nightStart: string;           // "HH:mm"
  nightEnd: string;
  minimumCharge: number;
  timeZone: string;
  applicableNow: RateType;
  upcomingHolidays: { date: string; name: string }[];   // date: "YYYY-MM-DD"
}

export interface ChargeSummary {
  rateType: RateType;
  hourlyRate: number;
  billedHours: number;
  minimumApplied: boolean;
  amount: number;
}

export interface RegisterPaymentRequest {
  entryId: number;
  method: PaymentMethod;
}

export interface PaymentResponse {
  id: number;
  entryId: number;
  plate: string;
  kind: PaymentKind;
  chargedFrom: string;          // ISO-8601 UTC
  chargedUntil: string;
  amount: number;
  method: PaymentMethod;
  paidAt: string;               // ISO-8601 UTC
  exitDeadline: string | null;  // RF-56: el pago más 15 minutos
  registeredBy: { id: number; name: string };
}
```
