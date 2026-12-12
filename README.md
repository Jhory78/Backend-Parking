# Backend Parqueadero

Backend del sistema de gestión de parqueadero — Grupo 5 (Desarrollo 2).

El proyecto está en la carpeta [`Parking/`](Parking/). Ahí están el código, la documentación y la
configuración de despliegue:

- [Parking/README.md](Parking/README.md): puesta en marcha, variables de entorno, endpoints y tests.
- [Parking/docs/ARCHITECTURE.md](Parking/docs/ARCHITECTURE.md): arquitectura hexagonal y reglas entre capas.
- [Parking/docs/API-INGRESOS-SALIDAS.md](Parking/docs/API-INGRESOS-SALIDAS.md): API de ingresos y salidas de vehículos.
- [Parking/docs/API-COBROS.md](Parking/docs/API-COBROS.md): API de tarifas, cobro y pago.
- [Parking/docs/API-PAGOS.md](Parking/docs/API-PAGOS.md): API de comprobantes, anulación de pagos y cancelación de ingresos.
- [Parking/docs/API-REPORTES.md](Parking/docs/API-REPORTES.md): API de reportes de ingresos, vehículos atendidos y ocupación, y su exportación a PDF y Excel.
- [Parking/docs/API-TURNOS.md](Parking/docs/API-TURNOS.md): API de cierre de turno.

## Inicio rápido

```bash
cd Parking
cp .env.example .env      # y completar los valores
docker compose up -d --build
```

Para compilar o correr los tests fuera de Docker se necesita **Java 21** (con versiones más nuevas,
Lombok no compila):

```bash
cd Parking
./mvnw test
```

## Despliegue

[`render.yaml`](render.yaml) está en la raíz porque Render lo lee desde ahí; despliega desde `Parking/`
(`rootDir: Parking`).
