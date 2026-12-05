# Sportmedics Gestión — Backend

Backend administrativo para **Sportmedics**, un gimnasio local de barrio.

> **Importante:** Sportmedics Gestión es una herramienta **administrativa y operativa** para gestionar alumnos, planes, membresías, pagos, pases diarios, gastos, asistencias opcionales e indicadores financieros. **No** es una aplicación de rutinas de entrenamiento ni un sistema de control de acceso con torniquetes o biometría.

---

## Stack tecnológico

- **Java 21** y **Spring Boot 4.1** (monolito modular)
- **Spring Web**, **Spring Data JPA**, **Spring Validation**
- **Spring Security** (sesiones HTTP con cookie `HttpOnly` + protección CSRF + control de acceso por roles `OWNER` / `TRAINER`)
- **MySQL 8.4** + **Flyway** (migraciones SQL versionadas)
- **Springdoc OpenAPI / Swagger UI**
- **JUnit 5** + **Mockito**

---

## Estructura de módulos

```text
src/main/java/cl/sportmedics/
├── config/       # Seguridad, CORS y OpenAPI
├── common/       # Enums y manejo global de errores (ApiError)
├── security/     # Autenticación (/api/v1/auth/**) y usuario actual
├── user/         # Administración de usuarios (/api/v1/users/**) y bootstrap del OWNER
├── student/      # Alumnos
├── membership/   # Planes de membresía y contrataciones históricas
├── daily_pass/   # Catálogo de pases diarios
├── payment/      # Pagos (mensualidades y pases diarios) y anulaciones trazables
├── attendance/   # Registro opcional de asistencias
├── expense/      # Gastos administrativos
└── audit/        # Auditoría centralizada (audit_logs)
```

---

## Requisitos previos

- **Java 21+**
- **Docker Desktop** (recomendado para levantar MySQL 8.4 con `docker-compose.yml`) o una instancia local de MySQL 8.4

---

## Cómo arrancar el sistema

### 1. Levantar MySQL con Docker

```powershell
docker compose up -d
```

Para verificar que el contenedor esté saludable:

```powershell
docker compose ps
```

### 2. Configurar variables de entorno (primer arranque)

Revisa [.env.example](.env.example) para ver todas las variables disponibles. Para crear automáticamente el usuario `OWNER` inicial (solo si aún no existe ninguno en la base de datos), define las variables de bootstrap en tu terminal antes de iniciar el backend:

**Windows (PowerShell):**

```powershell
$env:BOOTSTRAP_OWNER_USERNAME="admin"
$env:BOOTSTRAP_OWNER_PASSWORD="TuPasswordSegura123!"
$env:BOOTSTRAP_OWNER_FULL_NAME="Dueño Sportmedics"
```

**Linux / macOS (Bash):**

```bash
export BOOTSTRAP_OWNER_USERNAME="admin"
export BOOTSTRAP_OWNER_PASSWORD="TuPasswordSegura123!"
export BOOTSTRAP_OWNER_FULL_NAME="Dueño Sportmedics"
```

> Si ya existe un usuario `OWNER` en MySQL, el bootstrap se omite automáticamente. Nunca commitees contraseñas reales en Git.

### 3. Iniciar el backend

**Windows (PowerShell):**

```powershell
.\mvnw.cmd spring-boot:run
```

**Linux / macOS:**

```bash
./mvnw spring-boot:run
```

Al arrancar:
- Flyway ejecuta automáticamente las migraciones en `src/main/resources/db/migration/`.
- El servidor queda disponible en `http://localhost:8080`.

### 4. Documentación interactiva (Swagger UI)

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **Especificación OpenAPI 3 (JSON):** http://localhost:8080/v3/api-docs

#### Cómo probar endpoints protegidos desde Swagger UI
Swagger UI tiene habilitado el manejo automático de CSRF (`XSRF-TOKEN` / `X-XSRF-TOKEN`):
1. Ejecuta **`GET /api/v1/auth/csrf`** una vez (emite la cookie `XSRF-TOKEN`).
2. Ejecuta **`POST /api/v1/auth/login`** con tu usuario y contraseña (Swagger enviará automáticamente el header CSRF y guardará la cookie de sesión `SPORTMEDICS_SESSION`).
3. Ya puedes ejecutar cualquier endpoint (`GET`, `POST`, `PUT`, `PATCH`) según el rol del usuario autenticado.

---

## Cargar datos de demostración (perfil `demo`)

Para poblar la base local con datos ficticios realistas (3 usuarios, 14 alumnos, planes de membresía y pases diarios, membresías vigentes/por vencer/vencidas/becado/con descuento, pagos completos/parciales/anulados, pases diarios anónimos, gastos y asistencias opcionales):

**Windows (PowerShell):**

```powershell
$env:SPRING_PROFILES_ACTIVE="dev,demo"
.\mvnw.cmd spring-boot:run
```

**Linux / macOS (Bash):**

```bash
SPRING_PROFILES_ACTIVE=dev,demo ./mvnw spring-boot:run
```

**Usuarios demo creados (contraseña por defecto `Demo1234!`, configurable con `DEMO_DEFAULT_PASSWORD`):**
- **`dueno.demo`** — rol `OWNER` (acceso completo, incluyendo dashboard financiero, gastos, planes, usuarios y anulación de pagos).
- **`profe.camila`** y **`profe.diego`** — rol `TRAINER` (vista operativa, alumnos, membresías, registro de pagos, venta de pases diarios y asistencias).

> El seeder solo corre con el perfil `demo` activo y es **idempotente**: si ya existen alumnos o planes en la base de datos, omite la carga automáticamente. Nunca activar `demo` en producción.

---

## Ejecutar pruebas

Con MySQL levantado (`docker compose up -d`), ejecuta toda la suite de pruebas unitarias y de integración:

```powershell
.\mvnw.cmd test
```

Para ejecutar solo pruebas unitarias (sin requerir MySQL):

```powershell
.\mvnw.cmd test "-Dtest=UserServiceTest,OwnerBootstrapRunnerTest"
```

---

## Autenticación y roles

El backend utiliza sesiones HTTP con cookie `SPORTMEDICS_SESSION` (`HttpOnly`, `SameSite=Lax`) y protección CSRF con cookie `XSRF-TOKEN` + header `X-XSRF-TOKEN`:

1. `GET /api/v1/auth/csrf` — emite la cookie `XSRF-TOKEN` y devuelve el token CSRF.
2. `POST /api/v1/auth/login` — inicia sesión (requiere header `X-XSRF-TOKEN`) y emite la cookie `SPORTMEDICS_SESSION`.
3. `GET /api/v1/auth/me` — devuelve los datos del usuario autenticado.
4. `POST /api/v1/auth/logout` — invalida la sesión en servidor y limpia la cookie.

**Roles disponibles:**
- **`OWNER`**: acceso completo (incluye administración de usuarios, catálogo de planes/precios, anulación de pagos, gastos e informes financieros).
- **`TRAINER`**: operación diaria (alumnos, consulta/contratación de membresías, registro de pagos, venta de pases diarios y asistencias opcionales).

---

## Detener MySQL

```powershell
docker compose down
```

*(Para eliminar también el volumen de datos local: `docker compose down -v`)*
