# Contrato API: reportes y su exportación (Sprint 5, RF-48 a RF-52)

## Generalidades

- **Solo `ADMIN`**: un operario recibe 403 y sin token se recibe 401.
- Los tres reportes reciben el mismo período: `from` y `to` son días `YYYY-MM-DD` **en la zona horaria del
  parqueadero** (`timeZone`, hoy `America/Bogota`), **los dos incluidos**.
- El período no puede empezar en el futuro y dura como máximo **366 días**. Puede terminar en el futuro: esos días
  salen vacíos.
- Montos en pesos enteros. Porcentajes con un decimal (`75.0`).
- Todos los reportes traen `from`, `to`, `timeZone` y `generatedAt` (ISO-8601 UTC), y una fila por **cada día** del
  período, también los días sin actividad, para que las gráficas no tengan huecos.
- Las listas por tipo de vehículo siguen siempre el orden `CAR`, `MOTORCYCLE`, y las de forma de pago el orden
  `CASH`, `CARD`, `TRANSFER`, aunque estén en cero.

**Errores comunes**

| Código | `fieldErrors` / `message` | Cuándo |
|---|---|---|
| 400 | `from`: `La fecha inicial es obligatoria` · `to`: `La fecha final es obligatoria` | Falta un parámetro |
| 400 | `from`: `La fecha inicial no puede ser posterior a la final` | |
| 400 | `from`: `La fecha inicial no puede ser futura` | |
| 400 | `to`: `El período no puede superar 366 días` | |
| 400 | `Valor inválido para el parámetro 'from'` (o `'to'`) | Fecha mal escrita, p. ej. `01/12/2026` |
| 403 | | Usuario sin rol `ADMIN` |

---

## `GET /reports/income?from=&to=`: ingresos económicos (RF-48)

El dinero recibido en el período, **por día, tipo de vehículo y forma de pago**. Un pago cuenta el día en que se
pagó (`paidAt`), no el día en que el vehículo entró. **Los pagos anulados no suman**: se informan aparte en `voided`.

```json
{
  "from": "2026-12-01",
  "to": "2026-12-02",
  "timeZone": "America/Bogota",
  "generatedAt": "2026-12-09T15:00:00Z",
  "total": { "amount": 10500, "payments": 2 },
  "byVehicleType": [
    { "vehicleType": "CAR", "amount": 9000, "payments": 1 },
    { "vehicleType": "MOTORCYCLE", "amount": 1500, "payments": 1 }
  ],
  "byPaymentMethod": [
    { "method": "CASH", "amount": 9000, "payments": 1 },
    { "method": "CARD", "amount": 1500, "payments": 1 },
    { "method": "TRANSFER", "amount": 0, "payments": 0 }
  ],
  "days": [
    {
      "date": "2026-12-01", "amount": 10500, "payments": 2,
      "byVehicleType": [
        { "vehicleType": "CAR", "amount": 9000, "payments": 1 },
        { "vehicleType": "MOTORCYCLE", "amount": 1500, "payments": 1 }
      ]
    },
    { "date": "2026-12-02", "amount": 0, "payments": 0, "byVehicleType": [ "..." ] }
  ],
  "voided": { "amount": 3000, "payments": 1 }
}
```

Los cobros pendientes (salidas sin pagar) no aparecen: el reporte es de dinero recibido.

---

## `GET /reports/vehicles?from=&to=`: vehículos atendidos (RF-49)

Cuántos vehículos se atendieron y cuáles, **por día y tipo de vehículo**. Un vehículo cuenta el día en que entró.
Los ingresos **cancelados** (registrados por error) no son vehículos atendidos: solo se cuentan en
`cancelledEntries`.

```json
{
  "from": "2026-12-01",
  "to": "2026-12-02",
  "timeZone": "America/Bogota",
  "generatedAt": "2026-12-09T15:00:00Z",
  "totalEntries": 4,
  "uniqueVehicles": 3,
  "cancelledEntries": 1,
  "stillInside": 1,
  "averageStayMinutes": 62,
  "byVehicleType": [
    { "vehicleType": "CAR", "entries": 3, "uniqueVehicles": 2, "averageStayMinutes": 78, "percentage": 75.0 },
    { "vehicleType": "MOTORCYCLE", "entries": 1, "uniqueVehicles": 1, "averageStayMinutes": 30, "percentage": 25.0 }
  ],
  "days": [
    { "date": "2026-12-01", "entries": 2,
      "byVehicleType": [ { "vehicleType": "CAR", "entries": 1 }, { "vehicleType": "MOTORCYCLE", "entries": 1 } ] }
  ],
  "entries": [
    {
      "entryId": 7, "plate": "ABC123", "vehicleType": "CAR", "space": "C-01",
      "entryTime": "2026-12-01T13:00:00Z", "exitTime": "2026-12-01T15:05:00Z", "durationMinutes": 125,
      "status": "CLOSED", "amountCharged": 9000, "paymentStatus": "PAID"
    }
  ]
}
```

| Campo | Significa |
|---|---|
| `totalEntries` | Ingresos no cancelados. Un vehículo que vino dos veces cuenta dos |
| `uniqueVehicles` | Placas distintas entre ellos |
| `stillInside` | De ellos, los que siguen dentro |
| `averageStayMinutes` | Promedio de los que ya salieron; `null` si ninguno salió |
| `percentage` | Parte de `totalEntries` de ese tipo |
| `entries` | El detalle, **en orden de llegada**. `amountCharged` es `null` mientras está dentro |

---

## `GET /reports/occupancy?from=&to=`: ocupación, horas pico y días de mayor afluencia (RF-50)

Cómo de lleno estuvo el parqueadero. El período se corta en **horas** (en la zona del parqueadero) hasta el momento
del reporte. La ocupación de una hora es el **promedio de vehículos estacionados** durante ella: dos vehículos media
hora cada uno cuentan como uno. Un vehículo está estacionado desde su ingreso hasta su salida; los ingresos
cancelados no cuentan. Los porcentajes son sobre `totalSpaces` (todas las plazas registradas).

```json
{
  "from": "2026-12-01",
  "to": "2026-12-02",
  "timeZone": "America/Bogota",
  "generatedAt": "2026-12-09T15:00:00Z",
  "totalSpaces": 30,
  "byHour": [
    { "hour": 0, "entries": 0, "averageVehicles": 0.0, "averageOccupancy": 0.0 },
    { "hour": 9, "entries": 2, "averageVehicles": 1.13, "averageOccupancy": 3.8 }
  ],
  "byWeekday": [
    { "dayOfWeek": "MONDAY", "days": 0, "entries": 0, "averageEntries": 0.0, "averageOccupancy": 0.0 },
    { "dayOfWeek": "TUESDAY", "days": 1, "entries": 2, "averageEntries": 2.0, "averageOccupancy": 0.4 }
  ],
  "days": [
    { "date": "2026-12-01", "entries": 2, "averageOccupancy": 0.4, "peakVehicles": 2, "peakHour": 9 }
  ],
  "peakHours": [9, 8, 10],
  "busiestDays": ["2026-12-01", "2026-12-02"],
  "busiestWeekday": "TUESDAY"
}
```

| Campo | Significa |
|---|---|
| `byHour` | Las 24 horas del día (0 a 23). `entries`: vehículos que llegaron a esa hora en todo el período. `averageVehicles` (dos decimales) y `averageOccupancy`: promedio de esa hora entre todos los días |
| `byWeekday` | Lunes a domingo. `days`: cuántos días de ese tipo tiene el período hasta hoy. `averageEntries`: llegadas por día de ese tipo |
| `days` | Cada día. `peakVehicles`: máximo de vehículos estacionados a la vez. `peakHour`: hora con más ocupación; `null` si estuvo vacío |
| `peakHours` | **Horas pico:** hasta 3 horas con mayor ocupación promedio, de mayor a menor (empates: la más temprana) |
| `busiestDays` | **Días de mayor afluencia:** hasta 3 días con más llegadas, de mayor a menor |
| `busiestWeekday` | Día de la semana con más llegadas en promedio; `null` si no llegó nadie |

Un vehículo que sigue dentro cuenta hasta el momento del reporte, y las horas que aún no han pasado no entran en los
promedios.

---

## Exportar a PDF y Excel (RF-51, RF-52)

| Endpoint | Reporte |
|---|---|
| `GET /reports/income/export?from=&to=&format=` | Ingresos |
| `GET /reports/vehicles/export?from=&to=&format=` | Vehículos atendidos |
| `GET /reports/occupancy/export?from=&to=&format=` | Ocupación |

`format` es `pdf` o `xlsx` (sin importar mayúsculas). Mismo período, mismos permisos (solo `ADMIN`) y mismos errores
que el reporte; además, 400 con `fieldErrors.format`: `El formato debe ser pdf o xlsx` si falta o es otro.

**200 OK**: el archivo, con

| Formato | `Content-Type` |
|---|---|
| `pdf` | `application/pdf` |
| `xlsx` | `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` |

y `Content-Disposition: attachment; filename="reporte-ingresos_2026-12-01_2026-12-31.pdf"` (`ingresos`, `vehiculos`
u `ocupacion`). El encabezado está expuesto por CORS.

Los dos formatos tienen el mismo contenido: título, período, fecha de generación, las cifras principales y las tablas
del reporte.

- **PDF:** A4 horizontal, listo para imprimir o enviar. Los encabezados de las tablas se repiten en cada página y
  el pie lleva el número de página.
- **Excel:** una hoja `Resumen` y una hoja por tabla (p. ej. `Ingresos por día`, `Detalle de vehículos`). Los montos,
  cantidades, porcentajes y fechas son **números y fechas de verdad**, con formato, no texto: se pueden ordenar,
  filtrar (cada hoja trae autofiltro y la fila de títulos fija) y usar en fórmulas. Los porcentajes ya vienen en
  puntos (`75.0` es 75 %).

Desde Angular:

```ts
this.http.get(url, { params: { from, to, format }, responseType: 'blob', observe: 'response' })
```

y descargar el `Blob` con un `<a download>` y `URL.createObjectURL`. Si falla, el cuerpo del error también llega como
`Blob`: hay que leerlo (`await blob.text()`) para obtener el `ApiError`.

---

## Tipos TypeScript sugeridos

```ts
type VehicleType = 'CAR' | 'MOTORCYCLE';
type PaymentMethod = 'CASH' | 'CARD' | 'TRANSFER';
type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

interface ReportHeader { from: string; to: string; timeZone: string; generatedAt: string; }

interface IncomeReport extends ReportHeader {
  total: { amount: number; payments: number };
  byVehicleType: { vehicleType: VehicleType; amount: number; payments: number }[];
  byPaymentMethod: { method: PaymentMethod; amount: number; payments: number }[];
  days: { date: string; amount: number; payments: number;
          byVehicleType: { vehicleType: VehicleType; amount: number; payments: number }[] }[];
  voided: { amount: number; payments: number };
}

interface VehiclesReport extends ReportHeader {
  totalEntries: number; uniqueVehicles: number; cancelledEntries: number; stillInside: number;
  averageStayMinutes: number | null;
  byVehicleType: { vehicleType: VehicleType; entries: number; uniqueVehicles: number;
                   averageStayMinutes: number | null; percentage: number }[];
  days: { date: string; entries: number; byVehicleType: { vehicleType: VehicleType; entries: number }[] }[];
  entries: { entryId: number; plate: string; vehicleType: VehicleType; space: string; entryTime: string;
             exitTime: string | null; durationMinutes: number | null; status: 'ACTIVE' | 'CLOSED';
             amountCharged: number | null; paymentStatus: 'NO_CHARGE' | 'PENDING' | 'PAID' }[];
}

interface OccupancyReport extends ReportHeader {
  totalSpaces: number;
  byHour: { hour: number; entries: number; averageVehicles: number; averageOccupancy: number }[];
  byWeekday: { dayOfWeek: DayOfWeek; days: number; entries: number; averageEntries: number;
               averageOccupancy: number }[];
  days: { date: string; entries: number; averageOccupancy: number; peakVehicles: number;
          peakHour: number | null }[];
  peakHours: number[];
  busiestDays: string[];
  busiestWeekday: DayOfWeek | null;
}
```
