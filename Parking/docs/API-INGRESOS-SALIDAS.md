# Contrato API: ingreso y salida de vehículos por placa (Sprint 3)

Para el equipo de frontend. Cubre las historias RF-01 a RF-11 y la salida de vehículos.

## Generalidades

- **Base URL:** `http://localhost:9200/pk/api`. Todas las rutas de abajo son relativas a ella.
- **Autenticación:** `Authorization: Bearer <accessToken>` en todas las peticiones. Pueden usarlas `ADMIN` y `OPERATOR`.
- **Fechas:** ISO-8601 en UTC con segundos, por ejemplo `2026-10-14T15:30:00Z`. El frontend las convierte a hora local.
- **Placas:** el backend las guarda y responde normalizadas: mayúsculas, sin espacios ni guiones (`abc-123` → `ABC123`).
  Para mostrarlas con guion (`ABC-123`), el formato lo aplica el frontend.
- **Enums:** `vehicleType` = `CAR | MOTORCYCLE`, `status` del ingreso = `ACTIVE | CLOSED`.
- **Errores:** siempre en el formato común. `fieldErrors` aparece solo en los errores de validación.

```json
{
  "timestamp": "2026-10-14T15:30:00.123Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Error de validación en los datos enviados",
  "path": "/entries",
  "fieldErrors": { "plate": "La placa es obligatoria" }
}
```

## Flujo

```
Ingreso:  foto ──► POST /entries/recognize ──► el operario confirma o corrige ──► POST /entries
                        │ 422
                        └──► formulario manual ─────────────────────────────────► POST /entries
Salida:   GET /entries/vehicle-status/{plate} ──► POST /payments ──► POST /entries/exit  (o POST /entries/exit/camera)
          (RF-56: primero el pago; hay 15 minutos para salir)
```

1. `POST /entries/recognize` lee la placa de la foto. **No registra nada.**
2. El operario confirma o corrige la placa, y `POST /entries` registra el ingreso y **asigna la plaza automáticamente**.
3. Para la salida (RF-56), el vehículo **paga primero** (`POST /payments`, ver [API-COBROS.md](API-COBROS.md)) y tiene
   **15 minutos** para salir. `POST /entries/exit` (placa escrita) o `POST /entries/exit/camera` (cámara de salida)
   cierra el ingreso, libera la plaza y abre la barrera de salida (simulada). Si debe algo responde 409. Un ingreso
   registrado por error se cancela con `POST /entries/{id}/cancel`: ver [API-PAGOS.md](API-PAGOS.md).

Cada ingreso o salida emite el evento SSE `occupancy` en `GET /spaces/stream`, el mismo de Sprint 2. No hay un
stream nuevo: el mapa y la alerta de ocupación se actualizan solos.

---

## `POST /entries/recognize`: leer la placa de una foto

`multipart/form-data` con el campo **`image`** (JPEG o PNG, máximo 5 MB).

```
POST /entries/recognize
Content-Type: multipart/form-data; boundary=...

image=<archivo>
```

En Angular:

```ts
const form = new FormData();
form.append('image', file);            // File de <input type="file" accept="image/jpeg,image/png" capture="environment">
this.http.post<PlateRecognitionResponse>(`${API}/entries/recognize`, form);   // sin fijar Content-Type a mano
```

**200 OK**

```json
{
  "plate": "ABC123",
  "confidence": 0.93,
  "lowConfidence": false,
  "vehicleType": "CAR",
  "validFormat": true,
  "alreadyInside": false
}
```

| Campo | Significado | Qué hacer en la UI |
|---|---|---|
| `plate` | Placa normalizada, con los errores típicos del OCR ya corregidos (O/0, I/1, B/8, S/5, Z/2) | Precargarla en un campo editable |
| `confidence` | Confianza del OCR, de 0 a 1 | — |
| `lowConfidence` | `true` si `confidence` < 0.80 (configurable en el backend) | Resaltar el campo y pedir que la revise |
| `vehicleType` | Tipo inferido del formato; `null` si el formato no es colombiano | Si es `null`, pedir el tipo |
| `validFormat` | La placa tiene formato de carro (`ABC123`) o de moto (`ABC12D`) | Si es `false`, pedir el tipo |
| `alreadyInside` | La placa ya tiene un ingreso activo | Avisar antes de confirmar (el ingreso daría 409) |

**Errores**

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `image`: `La imagen es obligatoria` | Archivo vacío |
| 400 | `Error de validación en los datos enviados` | `image`: `El archivo es obligatorio` | Falta el campo `image` |
| 400 | `Error de validación en los datos enviados` | `image`: `La imagen no puede superar 5 MB` | Más de 5 MB |
| 400 | `Error de validación en los datos enviados` | `image`: `La imagen debe ser JPEG o PNG` | Otro formato (se revisa el contenido, no la extensión) |
| 413 | `El archivo supera el tamaño máximo permitido` | — | Más de 10 MB (límite duro del servidor) |
| 415 | `Tipo de contenido no soportado` | — | La petición no es `multipart/form-data` |
| 422 | `No se pudo leer la placa, ingrésala manualmente` | — | El OCR no encontró placa, falló o no está configurado. **Pasar al ingreso manual** |
| 401 | `Se requiere autenticación para acceder a este recurso` | — | Sin token o token vencido |

> Conviene validar en el frontend el tipo (JPEG/PNG) y el tamaño (≤ 5 MB) antes de subir la foto, y reducir la
> resolución si la cámara del celular genera archivos más grandes.

---

## `POST /entries`: registrar un ingreso

**Request**

```json
{ "plate": "ABC-123", "vehicleType": "CAR" }
```

- `plate`: obligatoria, en cualquier formato (`abc-123`, `ABC 123`...). Después de normalizarla debe tener entre 4 y 8 letras o números.
- `vehicleType`: **opcional** si la placa tiene formato colombiano (carro `ABC123`, moto `ABC12D`). **Obligatorio**
  en otro caso (placas extranjeras, diplomáticas...). Si se envía, tiene prioridad sobre el tipo inferido.

**201 Created**

```json
{
  "id": 15,
  "plate": "ABC123",
  "vehicleType": "CAR",
  "space": { "id": 3, "code": "C-03" },
  "entryTime": "2026-10-14T15:30:00Z",
  "exitTime": null,
  "durationMinutes": null,
  "status": "ACTIVE"
}
```

La plaza asignada es la primera libre del tipo, en orden de código (`C-01`, `C-02`...). Dos ingresos simultáneos
nunca reciben la misma plaza.

**Errores**

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `plate`: `La placa es obligatoria` | Placa vacía o sin letras ni números |
| 400 | `Error de validación en los datos enviados` | `plate`: `La placa debe tener entre 4 y 8 letras o números` | Placa demasiado corta o larga |
| 400 | `Error de validación en los datos enviados` | `vehicleType`: `No se reconoce el formato de la placa; indica el tipo de vehículo` | Formato no colombiano y sin `vehicleType` |
| 400 | `El cuerpo de la petición no es válido` | — | `vehicleType` distinto de `CAR`/`MOTORCYCLE`, o JSON mal formado |
| 409 | `El vehículo ABC123 ya se encuentra dentro` | — | La placa ya tiene un ingreso activo (RF-11) |
| 409 | `No hay espacios disponibles para carros` | — | No hay plaza libre de carro, o la barrera está bloqueada (RF-06..08) |
| 409 | `No hay espacios disponibles para motos` | — | Igual, para motos |

---

## `POST /entries/exit`: registrar una salida

**Request**

```json
{ "plate": "ABC123" }
```

RF-56: solo sale un vehículo que no debe nada, es decir, que pagó hace 15 minutos o menos. La salida libera la
plaza, abre la barrera de salida y queda en la auditoría (`VEHICLE_EXIT_REGISTERED`, con `source=MANUAL` o
`CAMERA`).

**200 OK**: el mismo `EntryResponse`, ya cerrado.

```json
{
  "id": 15,
  "plate": "ABC123",
  "vehicleType": "CAR",
  "space": { "id": 3, "code": "C-03" },
  "entryTime": "2026-10-14T15:30:00Z",
  "exitTime": "2026-10-14T17:05:00Z",
  "durationMinutes": 95,
  "status": "CLOSED",
  "charge": { "rateType": "STANDARD", "hourlyRate": 3000, "billedHours": 2, "minimumApplied": false, "amount": 6000 },
  "paymentStatus": "PAID",
  "payment": { "id": 31, "kind": "STAY", "amount": 6000, "method": "CASH", "paidAt": "2026-10-14T17:00:00Z", "registeredBy": { "id": 2, "name": "Operario" } },
  "amountPaid": 6000
}
```

`durationMinutes` son minutos completos (95 minutos y 59 segundos son `95`). `charge` es el cobro de la estadía,
`payment` el último pago válido y `amountPaid` la suma de los pagos válidos (estadía más tiempo adicional): ver
[API-COBROS.md](API-COBROS.md).

**Errores**

| Código | `message` | `fieldErrors` | Cuándo |
|---|---|---|---|
| 400 | `Error de validación en los datos enviados` | `plate`: `La placa es obligatoria` | Placa vacía |
| 400 | `Error de validación en los datos enviados` | `plate`: `La placa debe tener entre 4 y 8 letras o números` | Placa demasiado corta o larga |
| 404 | `No hay un ingreso activo para la placa ABC123` | — | La placa no está dentro |
| 409 | `El vehículo ABC123 debe pagar $ 9.000 antes de salir` | — | No ha pagado la estadía |
| 409 | `El vehículo ABC123 superó los 15 minutos para salir después de pagar; debe pagar $ 3.000 de tiempo adicional` | — | Pagó hace más de 15 minutos |

### `POST /entries/exit/camera`: salida con la cámara de salida (RF-23, RF-24, RF-56)

`multipart/form-data` con el campo `image` (JPEG o PNG, máx. 5 MB). La cámara lee la placa y registra la salida
igual que `POST /entries/exit`, con la misma respuesta y los mismos 404 y 409. Responde 400 si la imagen no es
válida y 422 si no se pudo leer la placa: el operario la escribe a mano.

---

## `GET /entries/active`: vehículos dentro

**200 OK**: lista de `EntryResponse` con `status: "ACTIVE"`, **del ingreso más reciente al más antiguo**.

```json
[
  {
    "id": 16,
    "plate": "XYZ12A",
    "vehicleType": "MOTORCYCLE",
    "space": { "id": 21, "code": "M-01" },
    "entryTime": "2026-10-14T15:42:10Z",
    "exitTime": null,
    "durationMinutes": null,
    "status": "ACTIVE"
  }
]
```

---

## `GET /entries`: historial con filtros (RF-10, RF-46)

Todos los ingresos, también los cerrados y cancelados, **del más reciente al más antiguo**. Todos los filtros son
opcionales y se combinan (deben cumplirse todos).

| Parámetro | Ejemplo | Filtra |
|---|---|---|
| `plate` | `ABC` | Placas que **contienen** el texto (se normaliza: `abc-1` busca `ABC1`) |
| `vehicleType` | `CAR`, `MOTORCYCLE` | Tipo de vehículo (Sprint 5) |
| `status` | `ACTIVE`, `CLOSED`, `CANCELLED` | Estado del ingreso (Sprint 5) |
| `from` | `2026-12-09T05:00:00Z` | Hora de ingreso **desde** (incluida), en UTC |
| `to` | `2026-12-10T05:00:00Z` | Hora de ingreso **hasta** (excluida), en UTC |
| `page`, `size` | `0`, `20` | Página desde 0; `size` entre 1 y 100 |

**200 OK**: `{ "content": EntryResponse[], "page", "size", "totalElements", "totalPages" }`.

| Código | `message` / `fieldErrors` | Cuándo |
|---|---|---|
| 400 | `Valor inválido para el parámetro 'vehicleType'` (o `'status'`, `'from'`, `'to'`) | Valor desconocido o fecha mal escrita |
| 400 | `from`: `La fecha inicial no puede ser posterior a la final` | |
| 400 | `page` / `size` | Página negativa o tamaño fuera de 1 a 100 |

Para filtrar por un día local de Bogotá (UTC-5), `from` es ese día a las `05:00:00Z` y `to` el día siguiente a la misma hora.

---

## `GET /entries/vehicle-status/{plate}`: estado actual de un vehículo (RF-47, Sprint 5)

Dónde está ahora el vehículo con esa placa y desde cuándo, según su **último ingreso no cancelado**. La placa se
normaliza (`abc-123` es `ABC123`).

**200 OK**

```json
{
  "plate": "ABC123",
  "state": "INSIDE",
  "checkedAt": "2026-12-09T15:05:00Z",
  "minutesInside": 125,
  "amountDue": {
    "kind": "STAY",
    "chargedFrom": "2026-12-09T13:00:00Z",
    "chargedUntil": "2026-12-09T15:05:00Z",
    "charge": { "rateType": "STANDARD", "hourlyRate": 3000, "billedHours": 3, "minimumApplied": false, "amount": 9000 }
  },
  "amountPaid": 0,
  "exitDeadline": null,
  "entry": { "id": 7, "plate": "ABC123", "space": { "id": 1, "code": "C-01" }, "entryTime": "2026-12-09T13:00:00Z", "status": "ACTIVE", "...": "EntryResponse completo" }
}
```

| `state` | Significa | `amountDue` |
|---|---|---|
| `INSIDE` | Está parqueado en `entry.space` desde `entry.entryTime` y debe pagar antes de salir | La estadía (`STAY`) o, si pagó hace más de 15 minutos, el tiempo adicional (`EXTRA`) |
| `READY_TO_LEAVE` | Ya pagó: puede salir hasta `exitDeadline` (el pago más 15 minutos) | `null` |
| `AWAITING_PAYMENT` | Salió sin pagar antes de RF-56: sigue ocupando `entry.space` (RF-34) | El cobro pendiente (`entry.charge`) |
| `LEFT` | Ya se fue | `null` |

`minutesInside` son los minutos hasta `checkedAt` mientras está dentro (`null` si ya salió). `amountPaid` es la
suma de los pagos válidos. `amountDue.chargedFrom` y `chargedUntil` son el periodo que cobraría un pago ahora.

**Errores**

| Código | `message` / `fieldErrors` | Cuándo |
|---|---|---|
| 400 | `plate`: `La placa debe tener entre 4 y 8 letras o números` | Placa demasiado corta o larga |
| 404 | `No hay registros de la placa ABC123` | La placa nunca entró, o todos sus ingresos se cancelaron |

---

## Cambios en Sprint 2 (retrocompatibles)

### `SpaceResponse` tiene dos campos nuevos

Aplica en `GET /spaces`, en `PATCH /spaces/{id}/status` y en `changedSpace` del evento SSE `occupancy`.

```json
{
  "id": 3,
  "code": "C-03",
  "vehicleType": "CAR",
  "status": "OCCUPIED",
  "currentPlate": "ABC123",
  "occupiedSince": "2026-10-14T15:30:00Z"
}
```

| Campo | Valor |
|---|---|
| `currentPlate` | Placa del vehículo registrado. `null` si la plaza está libre **o se ocupó a mano** con el `PATCH` |
| `occupiedSince` | Hora de ingreso de ese vehículo. `null` en los mismos casos |

### `PATCH /spaces/{id}/status`

| Código | `message` | Cuándo |
|---|---|---|
| 409 | `La plaza tiene un vehículo registrado; registra su salida` | Se intenta liberar (`AVAILABLE`) una plaza con un ingreso activo. Hay que usar `POST /entries/exit` |

Desde el Sprint 5 sí se puede liberar a mano la plaza de un vehículo que ya salió sin pagar (RF-34).

Marcar `OCCUPIED` a mano sigue permitido (por ejemplo, un vehículo que entró sin registrarse); en ese caso
`currentPlate` y `occupiedSince` quedan en `null`.

### Barrera y alertas

Funcionan igual que en Sprint 2: si un ingreso ocupa la última plaza, el evento SSE trae `level: "FULL"` y
`entryBlocked: true`, y desde ese momento `POST /entries` responde 409 hasta que salga un vehículo.

---

## Tipos TypeScript sugeridos

```ts
export type VehicleType = 'CAR' | 'MOTORCYCLE';
export type EntryStatus = 'ACTIVE' | 'CLOSED';

export interface PlateRecognitionResponse {
  plate: string;
  confidence: number;
  lowConfidence: boolean;
  vehicleType: VehicleType | null;
  validFormat: boolean;
  alreadyInside: boolean;
}

export interface RegisterEntryRequest {
  plate: string;
  vehicleType?: VehicleType;
}

export interface RegisterExitRequest {
  plate: string;
}

export interface EntryResponse {
  id: number;
  plate: string;
  vehicleType: VehicleType;
  space: { id: number; code: string };
  entryTime: string;            // ISO-8601 UTC
  exitTime: string | null;
  durationMinutes: number | null;
  status: EntryStatus;
  registeredBy: { id: number; name: string } | null;
  // Sprint 4: ver API-COBROS.md
  charge: ChargeSummary | null;
  paymentStatus: PaymentStatus;
  payment: EntryPayment | null;   // el último pago válido
  amountPaid: number;             // RF-56: suma de los pagos válidos
}

// RF-47, RF-56: GET /entries/vehicle-status/{plate}
export type VehicleState = 'INSIDE' | 'READY_TO_LEAVE' | 'AWAITING_PAYMENT' | 'LEFT';

export interface VehicleStatusResponse {
  plate: string;
  state: VehicleState;
  checkedAt: string;
  minutesInside: number | null;
  amountDue: { kind: 'STAY' | 'EXTRA'; chargedFrom: string; chargedUntil: string; charge: ChargeSummary } | null;
  amountPaid: number;
  exitDeadline: string | null;    // solo con READY_TO_LEAVE
  entry: EntryResponse;
}

// Campos nuevos en SpaceResponse
export interface SpaceResponse {
  id: number;
  code: string;
  vehicleType: VehicleType;
  status: 'AVAILABLE' | 'OCCUPIED';
  currentPlate: string | null;
  occupiedSince: string | null;
}
```
