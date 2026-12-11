# Contrato API: comprobantes, anulación de pagos y liberación de la plaza (Sprint 5)

Para el equipo de frontend. Cubre RF-31 a RF-34 y la cancelación de un ingreso por error. Continúa
[API-COBROS.md](API-COBROS.md); las generalidades (base URL, token, fechas en UTC, formato de errores) son las de
[API-INGRESOS-SALIDAS.md](API-INGRESOS-SALIDAS.md).

## Qué cambia en el flujo (RF-34)

```
POST /entries/exit ──► el vehículo sale, la plaza SIGUE OCUPADA ──► POST /payments ──► la plaza se libera
```

- `POST /entries/exit` cierra el ingreso y calcula el cobro, pero **ya no libera la plaza**: queda `OCCUPIED`
  con su `currentPlate` y el campo nuevo **`awaitingPayment: true`** de `SpaceResponse` hasta que se pague. La
  salida emite el evento SSE `occupancy` con ese cambio, así que el mapa puede mostrar la plaza como "pendiente de
  pago" (el vehículo ya no está dentro).
- `POST /payments` libera la plaza y emite el evento SSE `occupancy`, igual que antes lo hacía la salida. Si el
  parqueadero estaba lleno, la barrera se desbloquea con el pago.
- **El vehículo se fue sin pagar:** `PATCH /spaces/{id}/status` con `AVAILABLE` libera una plaza con
  `awaitingPayment: true` (antes daba 409).
  El cobro sigue `PENDING` y se puede pagar después. Con el vehículo todavía dentro sigue dando 409.
- La misma placa puede volver a entrar antes de pagar la estadía anterior: recibe otra plaza.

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
  "exitTime": "2026-12-09T15:05:00Z",
  "durationMinutes": 125,
  "charge": { "rateType": "STANDARD", "hourlyRate": 3000, "billedHours": 3, "minimumApplied": false, "amount": 9000 },
  "method": "CASH",
  "paidAt": "2026-12-09T15:05:00Z",
  "registeredBy": { "id": 4, "name": "Operator" },
  "voided": false,
  "voidedAt": null,
  "voidReason": null
}
```

Un pago anulado conserva su comprobante, con `voided: true`: hay que mostrarlo como **ANULADO**.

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
- El ingreso vuelve a `paymentStatus: "PENDING"` (y `payment: null`) en el historial, y se puede pagar otra vez
  con `POST /payments`. Ese nuevo pago no toca la plaza: ya se había liberado.
- La auditoría registra `PAYMENT_VOIDED` (RF-33): en `oldValue` el pago anulado (monto, método, placa, quién lo
  registró) y en `newValue` la hora y el motivo.

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `reason`: `El motivo es obligatorio` | Falta el motivo |
| 400 | `Error de validación en los datos enviados` | `reason`: `El motivo debe tener entre 5 y 255 caracteres` | Motivo muy corto o largo |
| 403 | `No tiene permisos para esta operación` | — | No es administrador |
| 404 | `El pago no existe` | — | `paymentId` desconocido |
| 409 | `El pago 7 ya fue anulado` | — | Ya estaba anulado |

---

## `POST /entries/{entryId}/cancel`: cancelar un ingreso por error

Para "Corregir placa": un ingreso registrado con la placa mal leída **se cancela** en vez de registrarle la salida.
No genera cobro y libera la plaza de inmediato. Con la regla del RF-34, registrar la salida dejaría la plaza
ocupada hasta pagar un cobro que no corresponde.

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
  exitTime: string;
  durationMinutes: number;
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
