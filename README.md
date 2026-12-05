# Sportmedics Gestión — Backend

Backend administrativo para **Sportmedics**, un gimnasio local de barrio.

> **Importante:** Sportmedics Gestión es una herramienta **administrativa y operativa** para gestionar alumnos, planes, membresías, pagos, pases diarios, gastos, asistencias opcionales e indicadores financieros. **No** es una aplicación de rutinas de entrenamiento ni un sistema de control de acceso con torniquetes o biometría.

---

## Stack tecnológico

- **Java 21** y **Spring Boot 4.1** (monolito modular)
- **Spring Web**, **Spring Data JPA**, **Spring Validation**
- **Spring Security** (sesiones HTTP con cookie `HttpOnly` + protección CSRF + control de acceso por roles `OWNER` / `TRAINER`)
- **MySQL 8.4** + **Flyway** (migraciones SQL versionadas `V1`, `V2`)
- **Springdoc OpenAPI / Swagger UI** (con soporte CSRF integrado)
- **JUnit 5** + **Mockito** (55 pruebas unitarias y de integración)

---

## Estructura de módulos

```text
src/main/java/cl/sportmedics/
├── config/       # Seguridad, CORS, OpenAPI, WebConfig (Clock/paginación) y DemoDataSeeder
├── common/       # Enums y manejo global de errores (ApiError)
├── security/     # Autenticación (/api/v1/auth/**) y usuario actual
├── user/         # Administración de usuarios (/api/v1/users/**) y bootstrap del OWNER
├── student/      # Alumnos (/api/v1/students/**)
├── membership/   # Planes de membresía (/api/v1/membership-plans/**) y membresías (/api/v1/memberships/**)
├── daily_pass/   # Catálogo de pases diarios (/api/v1/daily-pass-plans/**)
├── payment/      # Pagos de mensualidades, pases diarios y anulaciones trazables (/api/v1/payments/**)
├── attendance/   # Registro opcional de asistencias (/api/v1/attendances/**)
├── expense/      # Gastos administrativos (/api/v1/expenses/**)
├── dashboard/    # Vista operativa y dashboard financiero (/api/v1/dashboard/**)
└── audit/        # Auditoría centralizada (audit_logs)
```

---

## Reglas de negocio principales

- **Membresías:** duración fija copiada del plan al contratar (snapshot de nombre, duración y precio); fecha de vencimiento inclusiva (`endDate = startDate + durationDays - 1`); renovación manual (anticipada continua desde `endDate + 1`, o desde hoy si ya venció); cambios de precio del catálogo no alteran contratos históricos.
- **Becados y descuentos:** al contratar o renovar una membresía se puede indicar `agreedPrice >= 0` (`0` para alumnos becados/cortesía, o un monto acordado con descuento). Los becados nacen con saldo `$0` y no distorsionan ingresos ni deudores.
- **Pagos y saldos:** los montos usan `BigDecimal` (`DECIMAL(12,2)`). Se permiten pagos parciales sobre membresías y se bloquean sobrepagos (`monto > saldo`). El saldo se calcula dinámicamente (`precio acordado - suma de pagos VALID`). No existe borrado físico: la anulación (`VOIDED`) es exclusiva de `OWNER` y guarda fecha, responsable y motivo.
- **Pases diarios:** independientes de las membresías, admiten ventas sin ficha de alumno (`studentId = null`), fecha de validez futura (`validOn`) y monto efectivamente cobrado. Nunca generan asistencias automáticamente.
- **Asistencias opcionales:** registro manual complementario, sin vínculo obligatorio con membresías ni pagos, marcado explícitamente como parcial en el dashboard.
- **Dashboard financiero:** los ingresos cuentan exclusivamente pagos `VALID`; los saldos pendientes no se suman a los ingresos; el resultado administrativo (`ingresos - gastos`) se identifica explícitamente como indicador administrativo simple y no utilidad contable/tributaria.

---

## Requisitos previos

- **Java 21+**
- **Docker Desktop** (recomendado para levantar MySQL 8.4 con `docker-compose.yml`) o una instancia local de MySQL 8.4

---

## Variables de entorno

Revisa [.env.example](.env.example). Principales variables configurables:

| Variable | Descripción | Valor por defecto (`dev`) |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Perfiles activos (`dev`, `dev,demo`, `test`) | `dev` |
| `SERVER_PORT` | Puerto HTTP del backend | `8080` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | Conexión a MySQL | `localhost` / `3306` / `sportmedics` |
| `DB_USERNAME` / `DB_PASSWORD` | Credenciales MySQL | `sportmedics_user` / `sportmedics_dev_pass` |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos para frontend React | `http://localhost:5173` |
| `SESSION_COOKIE_SECURE` | Cookie `Secure` (`true` en producción HTTPS) | `false` |
| `BOOTSTRAP_OWNER_USERNAME` / `BOOTSTRAP_OWNER_PASSWORD` | Crea el primer `OWNER` si no existe ninguno | *(vacío)* |
| `DEMO_DEFAULT_PASSWORD` | Contraseña de usuarios demo (solo perfil `demo`) | `Demo1234!` |

---

## Cómo arrancar el sistema

### 1. Levantar MySQL con Docker

```powershell
docker compose up -d
docker compose ps
```

### 2. Iniciar el backend

**Modo normal (desarrollo):**

```powershell
.\mvnw.cmd spring-boot:run
```

*(Opcional para crear el primer `OWNER` en una BD vacía sin datos demo:)*

```powershell
$env:BOOTSTRAP_OWNER_USERNAME="admin"
$env:BOOTSTRAP_OWNER_PASSWORD="TuPasswordSegura123!"
$env:BOOTSTRAP_OWNER_FULL_NAME="Dueño Sportmedics"
.\mvnw.cmd spring-boot:run
```

**Modo con datos de demostración ficticios (perfil `dev,demo`):**

```powershell
$env:SPRING_PROFILES_ACTIVE="dev,demo"
.\mvnw.cmd spring-boot:run
```

Carga de forma idempotente 3 usuarios ficticios, 14 alumnos, 3 planes de membresía, 2 pases diarios, 11 membresías (vigentes, por vencer, vencidas, becado y descuento), 14 pagos (completos, parciales, anulado y pases anónimos), 5 gastos y 6 asistencias:
- **`dueno.demo`** / `Demo1234!` (`OWNER`)
- **`profe.camila`** y **`profe.diego`** / `Demo1234!` (`TRAINER`)

> Nunca activar el perfil `demo` en producción ni commitear contraseñas reales en Git.

### 3. Probar en Swagger UI

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **Contrato OpenAPI 3 (JSON):** http://localhost:8080/v3/api-docs

Pasos en Swagger UI (con soporte CSRF automático habilitado):
1. Ejecuta **`GET /api/v1/auth/csrf`** una vez.
2. Ejecuta **`POST /api/v1/auth/login`** con tu usuario y contraseña.
3. Ejecuta cualquier endpoint según el rol autenticado.

---

## Resumen de endpoints API REST (`/api/v1`)

| Módulo | Endpoints principales | Roles |
|---|---|---|
| **Autenticación** | `GET /auth/csrf`, `POST /auth/login` (públicos) · `GET /auth/me`, `POST /auth/logout` | Público / Autenticado |
| **Usuarios** | `GET /users`, `GET /users/{id}`, `POST /users`, `PUT /users/{id}`, `PATCH /users/{id}/status`, `PATCH /users/{id}/password` | Solo `OWNER` |
| **Alumnos** | `GET /students` (`?query=&status=`), `GET /students/{id}`, `POST /students`, `PUT /students/{id}`, `PATCH /students/{id}/status`, `GET /students/{id}/memberships`, `GET /students/{id}/payments`, `GET /students/{id}/attendances` | `OWNER`, `TRAINER` |
| **Planes de membresía** | `GET /membership-plans` (`?activeOnly=`), `GET /membership-plans/{id}` · `POST`, `PUT /{id}`, `PATCH /{id}/status` | Lectura: ambos · Escritura: solo `OWNER` |
| **Planes de pases diarios** | `GET /daily-pass-plans` (`?activeOnly=`), `GET /daily-pass-plans/{id}` · `POST`, `PUT /{id}`, `PATCH /{id}/status` | Lectura: ambos · Escritura: solo `OWNER` |
| **Membresías** | `GET /memberships` (`?studentId=&status=`), `GET /memberships/expiring?days=7`, `GET /memberships/{id}`, `GET /memberships/{id}/payments`, `POST /memberships`, `POST /memberships/{id}/renew`, `POST /memberships/{id}/cancel` | `OWNER`, `TRAINER` |
| **Pagos y pases diarios** | `GET /payments` (filtros), `GET /payments/{id}`, `POST /payments` · `POST /payments/{id}/void` | Registro/consulta: ambos · Anulación: solo `OWNER` |
| **Asistencias** | `GET /attendances` (`?studentId=&fromDate=&toDate=`), `POST /attendances` | `OWNER`, `TRAINER` |
| **Gastos** | `GET /expenses` (`?category=&fromDate=&toDate=`), `GET /expenses/{id}`, `POST /expenses` | Solo `OWNER` |
| **Dashboard** | `GET /dashboard/operational` · `GET /dashboard/summary`, `GET /dashboard/revenue`, `GET /dashboard/revenue-by-type` | Operativo: ambos · Financiero: solo `OWNER` |

---

## Ejecutar pruebas

Con MySQL levantado (`docker compose up -d`), ejecuta la suite completa (55 pruebas):

```powershell
.\mvnw.cmd test
```

Para ejecutar solo las pruebas unitarias (sin requerir MySQL):

```powershell
.\mvnw.cmd test "-Dtest=UserServiceTest,OwnerBootstrapRunnerTest,MembershipServiceTest,PaymentServiceTest,DemoDataSeederTest"
```

---

## Detener MySQL

```powershell
docker compose down
```

*(Para eliminar también el volumen de datos local: `docker compose down -v`)*
