# Contrato API: comprobantes, anulación de pagos y liberación de la plaza (Sprint 5)

Para el equipo de frontend. Cubre RF-31 a RF-34 y la cancelación de un ingreso por error. Continúa
[API-COBROS.md](API-COBROS.md); las generalidades (base URL, token, fechas en UTC, formato de errores) son las de
[API-INGRESOS-SALIDAS.md](API-INGRESOS-SALIDAS.md).

## La plaza y el pago (RF-34, RF-56)

```
POST /payments ──► (15 minutos) ──► POST /entries/exit ──► la plaza se libera y se abre la barrera de salida
```

- RF-56: el vehículo **paga antes de salir**, así que la salida libera la plaza y emite el evento SSE `occupancy`.
  Si el parqueadero estaba lleno, la barrera de entrada se desbloquea con la salida.
- **Datos anteriores a RF-56:** un vehículo que salió sin pagar dejó su plaza `OCCUPIED` con su `currentPlate` y
  **`awaitingPayment: true`** de `SpaceResponse`. `POST /payments` sobre ese ingreso libera la plaza.
- **El vehículo se fue sin pagar:** `PATCH /spaces/{id}/status` con `AVAILABLE` libera una plaza con
  `awaitingPayment: true`. El cobro sigue `PENDING` y se puede pagar después. Con el vehículo todavía dentro da
  409.
- La misma placa puede volver a entrar antes de pagar una estadía anterior pendiente: recibe otra plaza.

---

## `GET /payments/{paymentId}/receipt`: comprobante de pago (RF-31)

Operarios y administradores. El `paymentId` es el `id` de `POST /payments` o `payment.id` del historial.

**200 OK**

```json
{
  "number": "RC-000007",
  "paymentId": 7,
  "entryId": 15,
  "plate": "ABC123",
  "vehicleType": "CAR",
  "space": "C-01",
  "entryTime": "2026-12-09T13:00:00Z",
  "exitTime": "2026-12-09T15:10:00Z",
  "durationMinutes": 130,
  "kind": "STAY",
  "chargedFrom": "2026-12-09T13:00:00Z",
  "chargedUntil": "2026-12-09T15:05:00Z",
  "charge": { "rateType": "STANDARD", "hourlyRate": 3000, "billedHours": 3, "minimumApplied": false, "amount": 9000 },
  "method": "CASH",
  "paidAt": "2026-12-09T15:05:00Z",
  "registeredBy": { "id": 4, "name": "Operator" },
  "voided": false,
  "voidedAt": null,
  "voidReason": null
}
```

Un pago anulado conserva su comprobante, con `voided: true`: hay que mostrarlo como **ANULADO**. `kind` dice si
el pago es de la estadía (`STAY`) o de tiempo adicional (`EXTRA`), y `chargedFrom`/`chargedUntil` el periodo
cobrado. Como se paga antes de salir, `exitTime` y `durationMinutes` son `null` si el vehículo sigue dentro.

| Código | `message` | Cuándo |
|---|---|---|
| 404 | `El pago no existe` | `paymentId` desconocido |

## `GET /payments/{paymentId}`: consultar un pago

Operarios y administradores. Devuelve `PaymentResponse` (ver tipos), anulado o no. Sirve para buscar el pago antes
de anularlo.

---

## `POST /payments/{paymentId}/void`: anular un pago (RF-32, RF-33)

**Solo `ADMIN`** (403 para operarios).

**Request**

```json
{ "reason": "Se registró con el método equivocado" }
```

**200 OK**: el `PaymentResponse` anulado (`voided: true`, `voidedAt`, `voidedBy`, `voidReason`).

- El pago **no se borra**: queda marcado como anulado, con quién, cuándo y por qué.
- RF-56: solo se anula el **último pago válido** del ingreso; así los periodos cobrados no quedan con huecos.
- Lo anulado vuelve a quedar por pagar:
  - **Vehículo dentro:** si se anula la estadía, el ingreso vuelve a `NO_CHARGE` y el nuevo pago se recalcula a la
    hora en que se haga; si se anula un tiempo adicional, vuelve a deberlo. No puede salir hasta pagar.
  - **Vehículo que ya salió:** el ingreso vuelve a `PENDING` y se puede pagar otra vez con `POST /payments`. Ese
    nuevo pago no toca la plaza: ya se había liberado.
- La auditoría registra `PAYMENT_VOIDED` (RF-33): en `oldValue` el pago anulado (monto, método, placa, quién lo
  registró) y en `newValue` la hora y el motivo.

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `reason`: `El motivo es obligatorio` | Falta el motivo |
| 400 | `Error de validación en los datos enviados` | `reason`: `El motivo debe tener entre 5 y 255 caracteres` | Motivo muy corto o largo |
| 403 | `No tiene permisos para esta operación` | — | No es administrador |
| 404 | `El pago no existe` | — | `paymentId` desconocido |
| 409 | `El pago 7 ya fue anulado` | — | Ya estaba anulado |
| 409 | `Solo se puede anular el último pago del ingreso; anula primero los pagos posteriores` | — | Hay un pago válido posterior |

---

## `POST /entries/{entryId}/cancel`: cancelar un ingreso por error

Para "Corregir placa": un ingreso registrado con la placa mal leída **se cancela** en vez de registrarle la salida.
No genera cobro y libera la plaza de inmediato. Registrar la salida exigiría pagar un cobro que no corresponde.

**Request**: `{ "reason": "La cámara leyó mal la placa" }` (5 a 255 caracteres).

**200 OK**: el `EntryResponse` con `status: "CANCELLED"`, `exitTime` (hora de la cancelación), `charge: null` y
`paymentStatus: "NO_CHARGE"`. La placa puede volver a ingresar.

- Un **operario** puede cancelar solo en los **primeros 15 minutos** del ingreso; un **administrador**, siempre.
- Queda en la auditoría (`VEHICLE_ENTRY_CANCELLED`) con el motivo.
- Los ingresos cancelados aparecen en el historial (`GET /entries`) con `status: "CANCELLED"`.

| Código | `message` | Cuándo |
|---|---|---|
| 400 | `Error de validación en los datos enviados` (`fieldErrors.reason`) | Falta el motivo o tiene menos de 5 caracteres |
| 404 | `El ingreso no existe` | `entryId` desconocido |
| 409 | `Solo se puede cancelar un ingreso en los primeros 15 minutos; después debe hacerlo un administrador o registrarse la salida` | Operario fuera de plazo |
| 409 | `El ingreso de ABC123 ya no está activo: el vehículo ya salió o el ingreso fue cancelado` | Ya salió o ya estaba cancelado |
| 409 | `El ingreso tiene pagos registrados; anúlalos antes de cancelarlo` | RF-56: ya pagó; primero un administrador anula los pagos |

`POST /payments` sobre un ingreso cancelado responde 409
`Este ingreso no tiene cobro: fue cancelado o se cerró antes de que existieran las tarifas`.

---

## Tipos TypeScript sugeridos

```ts
export type EntryStatus = 'ACTIVE' | 'CLOSED' | 'CANCELLED';

// SpaceResponse: campo nuevo
//   awaitingPayment: boolean;   // el vehículo ya salió; la plaza se libera al pagar (RF-34)

export interface PaymentResponse {
  id: number;
  entryId: number;
  plate: string;
  amount: number;
  method: PaymentMethod;
  paidAt: string;                                   // ISO-8601 UTC
  registeredBy: { id: number; name: string };
  voided: boolean;
  voidedAt: string | null;
  voidedBy: { id: number; name: string } | null;
  voidReason: string | null;
}

export interface ReceiptResponse {
  number: string;                                   // "RC-000007"
  paymentId: number;
  entryId: number;
  plate: string;
  vehicleType: VehicleType;
  space: string;                                    // código de la plaza
  entryTime: string;
  exitTime: string | null;                          // null si sigue dentro (RF-56)
  durationMinutes: number | null;
  kind: PaymentKind;                                // 'STAY' | 'EXTRA'
  chargedFrom: string;
  chargedUntil: string;
  charge: ChargeSummary;
  method: PaymentMethod;
  paidAt: string;
  registeredBy: { id: number; name: string };
  voided: boolean;
  voidedAt: string | null;
  voidReason: string | null;
}

export interface ReasonRequest {
  reason: string;                                   // 5 a 255 caracteres
}
```
