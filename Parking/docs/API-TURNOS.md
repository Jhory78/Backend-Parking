# Contrato API: cierre de turno (Sprint 5, RF-53)

## Generalidades

- Todo usuario autenticado (operario o administrador) cierra **su propio** turno.
- **No hay que abrir un turno.** El turno activo de un usuario va desde su cierre anterior hasta ahora. Si nunca ha
  cerrado uno, va desde su primer movimiento. Así ningún movimiento queda por fuera de un turno.
- Un movimiento hecho en el instante exacto de un cierre pertenece al turno que se cierra.
- **Movimientos del turno:**
  - los ingresos que **registró** el usuario;
  - las salidas que **registró** (desde el Sprint 5 se guarda quién registra cada salida);
  - los pagos que **cobró**.
- Un **pago anulado** no es dinero del turno: no suma en los totales y se cuenta aparte.
- Un **ingreso cancelado** (registrado por error) no es un vehículo atendido: se cuenta aparte.
- Montos en pesos enteros. Horas en ISO-8601 UTC.

| Endpoint | Para qué |
|---|---|
| `GET /shifts/current` | Ver el turno activo (lo que se cerraría) |
| `POST /shifts/current/close` | Cerrarlo |
| `GET /shifts/closures` | Cierres entregados |
| `GET /shifts/closures/{id}` | Un cierre con su detalle |
| `GET /shifts/closures/{id}/export?format=pdf\|xlsx` | El cierre en PDF o Excel, para entregarlo |

Un **administrador** ve todos los cierres. Un **operario** solo ve los suyos: el de otro le responde 404.

---

## `GET /shifts/current`: turno activo

**200 OK**

```json
{
  "operatorId": 5,
  "operatorName": "Ana Pérez",
  "startedAt": "2026-12-09T13:00:00Z",
  "endedAt": "2026-12-09T15:00:00Z",
  "entries": 2,
  "exits": 2,
  "cancelledEntries": 1,
  "entriesByVehicleType": [ { "vehicleType": "CAR", "entries": 1 }, { "vehicleType": "MOTORCYCLE", "entries": 1 } ],
  "paymentCount": 1,
  "totalAmount": 3000,
  "byPaymentMethod": [
    { "method": "CASH", "amount": 3000, "payments": 1 },
    { "method": "CARD", "amount": 0, "payments": 0 },
    { "method": "TRANSFER", "amount": 0, "payments": 0 }
  ],
  "voidedPayments": 1,
  "voidedAmount": 1500,
  "expectedCash": 3000,
  "movements": [
    { "at": "2026-12-09T13:00:00Z", "type": "ENTRY", "entryId": 7, "plate": "ABC123", "vehicleType": "CAR",
      "space": "C-01", "cancelled": false, "amountCharged": null },
    { "at": "2026-12-09T14:00:00Z", "type": "EXIT", "entryId": 7, "plate": "ABC123", "vehicleType": "CAR",
      "space": "C-01", "cancelled": false, "amountCharged": 3000 }
  ],
  "payments": [
    { "paymentId": 3, "paidAt": "2026-12-09T14:00:00Z", "plate": "ABC123", "method": "CASH", "amount": 3000,
      "voided": false }
  ]
}
```

| Campo | Significa |
|---|---|
| `startedAt` | Cierre anterior, o el primer movimiento. **`null` si no hay movimientos** |
| `endedAt` | Ahora (o el cierre, en el detalle de un cierre) |
| `entries` | Ingresos registrados que no se cancelaron |
| `expectedCash` | Pagos válidos en efectivo: lo que el operario debe entregar |
| `movements` | Ingresos (`ENTRY`, con `cancelled`) y salidas (`EXIT`, con `amountCharged`), del más antiguo al más reciente |
| `payments` | Pagos cobrados, del más antiguo al más reciente; los anulados con `voided: true` |

El turno está vacío (no hay nada que cerrar) cuando `movements` y `payments` están vacíos.

---

## `POST /shifts/current/close`: cerrar el turno

Body opcional (puede ir vacío, `{}`):

```json
{ "cashCounted": 2500, "notes": "Faltaron 500 en caja" }
```

| Campo | Validación |
|---|---|
| `cashCounted` | Efectivo que el operario contó y entrega. Opcional; entre 0 y 1.000.000.000 |
| `notes` | Observaciones para la administración. Opcional; hasta 500 caracteres; se recortan los espacios |

**201 Created**: `ShiftClosureResponse`

```json
{
  "id": 12,
  "operator": { "id": 5, "name": "Ana Pérez" },
  "startedAt": "2026-12-09T13:00:00Z",
  "closedAt": "2026-12-09T15:00:00Z",
  "entries": 2,
  "exits": 2,
  "cancelledEntries": 1,
  "payments": 1,
  "totalAmount": 3000,
  "cashAmount": 3000,
  "cardAmount": 0,
  "transferAmount": 0,
  "voidedPayments": 1,
  "voidedAmount": 1500,
  "cashCounted": 2500,
  "cashDifference": -500,
  "notes": "Faltaron 500 en caja",
  "detail": { "...": "igual que GET /shifts/current" }
}
```

- **Los totales quedan fijos al cerrar.** Si después se anula un pago del turno, el cierre no cambia; en
  `detail.payments` ese pago aparece con `voided: true`.
- `cashDifference` es `cashCounted - cashAmount`: **negativo si falta dinero**. Es `null` si no se declaró
  `cashCounted`.
- El siguiente turno empieza en `closedAt`.
- Queda en la auditoría como `SHIFT_CLOSED` (`entityType: SHIFT_CLOSURE`).

**Errores**

| Código | `message` / `fieldErrors` | Cuándo |
|---|---|---|
| 400 | `cashCounted`: `El efectivo contado no puede ser negativo` | |
| 400 | `notes`: `Las observaciones no pueden superar 500 caracteres` | |
| 409 | `No hay movimientos en el turno para cerrar` | Turno vacío |
| 409 | `Este turno ya fue cerrado` | Se cerró dos veces al mismo tiempo |

---

## `GET /shifts/closures?operatorId=&page=0&size=20`: cierres entregados

**200 OK**: `{ "content": ShiftClosureResponse[], "page", "size", "totalElements", "totalPages" }`, del cierre más
reciente al más antiguo, con `detail: null`. `operatorId` filtra por operario (solo para administradores: un operario
siempre recibe los suyos). `size` entre 1 y 100.

## `GET /shifts/closures/{id}`: un cierre

**200 OK**: `ShiftClosureResponse` con `detail`. **404** `Cierre de turno no encontrado` si no existe o es de otro
operario (y quien consulta no es administrador).

## `GET /shifts/closures/{id}/export?format=pdf|xlsx`: entregar el cierre

El cierre como archivo, igual que los reportes ([API-REPORTES.md](API-REPORTES.md#exportar-a-pdf-y-excel-rf-51-rf-52)):
resumen (operario, inicio, cierre, cantidades, total cobrado, efectivo esperado, contado y diferencia), cobros por
forma de pago, movimientos y pagos. Nombre: `cierre-turno_12_2026-12-09.pdf`. Mismos permisos que
`GET /shifts/closures/{id}`.

---

## Tipos TypeScript sugeridos

```ts
type VehicleType = 'CAR' | 'MOTORCYCLE';
type PaymentMethod = 'CASH' | 'CARD' | 'TRANSFER';

interface ShiftSummary {
  operatorId: number;
  operatorName: string;
  startedAt: string | null;
  endedAt: string;
  entries: number;
  exits: number;
  cancelledEntries: number;
  entriesByVehicleType: { vehicleType: VehicleType; entries: number }[];
  paymentCount: number;
  totalAmount: number;
  byPaymentMethod: { method: PaymentMethod; amount: number; payments: number }[];
  voidedPayments: number;
  voidedAmount: number;
  expectedCash: number;
  movements: { at: string; type: 'ENTRY' | 'EXIT'; entryId: number; plate: string; vehicleType: VehicleType;
               space: string; cancelled: boolean; amountCharged: number | null }[];
  payments: { paymentId: number; paidAt: string; plate: string; method: PaymentMethod; amount: number;
              voided: boolean }[];
}

interface CloseShiftRequest { cashCounted?: number | null; notes?: string | null; }

interface ShiftClosureResponse {
  id: number;
  operator: { id: number; name: string };
  startedAt: string;
  closedAt: string;
  entries: number;
  exits: number;
  cancelledEntries: number;
  payments: number;
  totalAmount: number;
  cashAmount: number;
  cardAmount: number;
  transferAmount: number;
  voidedPayments: number;
  voidedAmount: number;
  cashCounted: number | null;
  cashDifference: number | null;
  notes: string | null;
  detail: ShiftSummary | null;
}
```
