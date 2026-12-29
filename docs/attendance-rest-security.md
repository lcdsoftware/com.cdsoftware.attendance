# Configuración segura de importación de marcaciones REST

El proceso `ImportAttendanceFromServerREST` consulta `I_Attendance` del servidor central y guarda las marcaciones del dispositivo en la tabla de importación local. Para el funcionamiento normal, instale una versión compatible del REST oficial del servidor central y configure una cuenta de integración distinta de una cuenta de administrador. No existe servidor, cuenta, contraseña, dispositivo ni contexto remoto predefinido en el código. La conexión se rechaza si falta configuración.

## Configurador del Sistema de iDempiere

Crear los siguientes parámetros en la compañía local y, si procede, organización correspondiente. Usar nombres exactos; los identificadores de cliente/rol/organización/bodega remotos corresponden al servidor central, no a la base local.

| Nombre | Valor |
|---|---|
| CDS_AT_BASE_URL | URL HTTPS del servidor central, sin usuario, contraseña, parámetros ni fragmentos. Puede terminar en /api/v1. |
| CDS_AT_REST_USERNAME | Usuario técnico dedicado y no privilegiado. No SuperUser. |
| CDS_AT_REST_PASSWORD_ENV | Nombre de variable de entorno del servicio que contiene la credencial, **no la contraseña**. Debe ajustarse a CDS_AT_REST_SECRET_<ID_CLIENTE_LOCAL> o CDS_AT_REST_SECRET_<ID_CLIENTE_LOCAL>_<SUFIJO>. |
| CDS_AT_REST_CLIENT_ID | ID numérico positivo de la compañía remota. |
| CDS_AT_REST_ROLE_ID | ID numérico positivo del rol remoto de mínimos permisos. |
| CDS_AT_REST_ORG_ID | ID numérico remoto; 0 únicamente si se autoriza la organización *. |
| CDS_AT_REST_WAREHOUSE_ID | ID numérico remoto o 0 cuando el contexto REST lo permita. |
| CDS_AT_REST_LANGUAGE | Idioma válido del contexto remoto (por ejemplo es_CL). |
| CDS_AT_REST_DEVICE_SN | Serial del dispositivo si el parámetro HR_AttendanceDevices_ID no se proporciona. Si se proporciona el parámetro, se usa el registro local activo y accesible. |

Los valores se resuelven según cliente/organización de la ejecución. Se pueden crear manualmente en el Configurador del Sistema; no se registra un valor por defecto en 2Pack y no se exportan credenciales. No configurar un valor global que conecte compañías distintas al mismo secreto. Limitar la edición de estos parámetros a administradores autorizados.

## Provisionar el secreto

La contraseña se debe entregar al proceso del servidor de iDempiere mediante un mecanismo de secretos protegido, no en AD_SysConfig, archivos de código, parámetros del proceso, Git ni logs. Ejemplo para una instalación Linux systemd: el administrador crea un archivo EnvironmentFile, aislado por instancia, de propietario root y modo 0600, y configura la variable CDS_AT_REST_SECRET_<ID_CLIENTE_LOCAL>. El contenido real se establece de forma interactiva en el servidor o mediante el gestor de secretos corporativo. Añadir la referencia EnvironmentFile a la unidad de servicio a través de un drop-in, ejecutar daemon-reload y reiniciar esa instancia en una ventana autorizada. No usar comandos que impriman el entorno de la aplicación ni pasar el secreto por la línea de comandos.

Asignar a la cuenta remota acceso REST de lectura únicamente a los registros necesarios de I_Attendance, con compañía y organización limitadas. En el cliente local, restringir el acceso al proceso, dispositivo y escritura en I_Attendance. Exigir HTTPS válido; el cliente no sigue redirecciones, por lo que un cambio de destino debe configurarse expresamente.

## Seguridad y pruebas

- Autenticación y consulta fallan si el servicio devuelve error; no se considera completada una consulta fallida.
- Se valida alcance local del rol, dispositivo explícito, URL y parámetros remotos antes de realizar la conexión. Se restringe el nombre de la variable de entorno al ámbito de la compañía local y se escapa el filtro OData.
- No se registran el token, cuerpo de autenticación, URL con parámetros ni datos personales de la respuesta. Las conexiones se cierran y tienen límites de tiempo y tamaño.
- El test aislado AttendanceRestConfigTest utiliza datos ficticios y no llama servidores. La prueba funcional requiere una central TEST autorizada, una cuenta dedicada y una base local TEST; no reutilizar credenciales previamente expuestas.
- Revisar los registros de procesos y logs históricos que pudieran contener tokens/datos sensibles. Un cambio de código no borra el historial de Git ni invalida credenciales o sesiones ya emitidas. Revocar/rotar cualquier credencial expuesta que siga vigente o reutilizada, aunque el servidor original haya sido dado de baja.
