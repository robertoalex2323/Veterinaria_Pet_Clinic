# Microservicio Chatbot Pet Clinic

Microservicio independiente en Flask para el widget flotante de Veterinaria Pet Clinic. Usa Gemini API para generar respuestas naturales y conserva memoria temporal por sesion.

## Que incluye

- `POST /chat`: recibe mensajes JSON y responde con Gemini.
- `POST /reset`: limpia el historial temporal de una sesion.
- `GET /health`: confirma estado del servicio y si Gemini esta activo.
- Memoria temporal en RAM con los ultimos mensajes por `session_id`.
- Deteccion de intencion usando el mensaje actual y el contexto reciente.
- Fallback local si falta la API key o Gemini falla.

## Configuracion

1. Crea una API key en Google AI Studio:
   https://aistudio.google.com/apikey

2. Copia el archivo de ejemplo:

```powershell
copy .env.example .env
```

3. Edita `.env`:

```env
GEMINI_API_KEY=tu_api_key_de_gemini
GEMINI_MODEL=gemini-2.0-flash
GEMINI_TEMPERATURE=0.8
GEMINI_MAX_OUTPUT_TOKENS=220
CHATBOT_HISTORY_LIMIT=10
CHATBOT_ALLOWED_ORIGINS=*
```

`CHATBOT_HISTORY_LIMIT=10` guarda los ultimos 10 mensajes de la sesion, contando mensajes del usuario y respuestas del bot. Puedes usar `CHATBOT_HISTORY_LIMIT=libre` o `0` para no limitar el historial en memoria mientras el servicio siga encendido.

## Ejecutar rapido

En PowerShell:

```powershell
cd C:\Users\Administrador\Documents\GitHub\Veterinaria_Pet_Clinic\chatbot_service
.\run_chatbot.ps1
```

Si PowerShell bloquea scripts, usa:

```powershell
cd C:\Users\Administrador\Documents\GitHub\Veterinaria_Pet_Clinic\chatbot_service
.\run_chatbot.bat
```

Con Docker no hace falta: `docker compose up --build` en la raiz levanta tambien este servicio
(contenedor `petclinic-chatbot`) y Spring lo llama en `http://chatbot:5000`. El puerto 5000 **no** se
publica fuera de Docker: el widget de chat pasa por Spring (`POST /api/chatbot/chat`).

### Token de servicio (`CHATBOT_API_TOKEN`)

Los endpoints internos de Spring que usa este servicio (`/api/chatbot/resumen`, `/mensajes`, `/historial`, etc.)
exigen la cabecera `X-Chatbot-Token`. Define el mismo valor en:

- `.env` de la raiz del proyecto (lo leen Spring y `docker compose`).
- `chatbot_service/.env` (lo lee `app.py` al ejecutarlo fuera de Docker).

Sin el token, el chat sigue respondiendo, pero no guarda historial ni puede consultar el resumen de Spring.

## Ejecutar manualmente en Visual Studio Code

Abre una terminal en VS Code y ejecuta:

```powershell
cd C:\Users\Administrador\Documents\GitHub\Veterinaria_Pet_Clinic\chatbot_service
py -3 -m pip install -r requirements.txt
py -3 app.py
```

Debe aparecer:

```text
Running on http://127.0.0.1:5000
```

Deja esa terminal abierta mientras usas el dashboard de Spring Boot.

## Probar

```powershell
Invoke-RestMethod http://localhost:5000/health
```

```powershell
Invoke-RestMethod -Method Post `
  -Uri http://localhost:5000/chat `
  -ContentType "application/json" `
  -Body '{"session_id":"demo","message":"Brayan perro manana tarde"}'
```

## Contrato JSON

Entrada:

```json
{
  "session_id": "web-123",
  "message": "Mi perro no quiere comer"
}
```

Salida:

```json
{
  "response": "Respuesta natural para mostrar en el widget",
  "intent": "symptoms",
  "session_id": "web-123",
  "history_size": 2,
  "provider": "gemini"
}
```

## Modelos de Machine Learning

| Endpoint | Rol | Que hace |
|---|---|---|
| `POST /diagnostico`, `POST /triaje/predecir` | Veterinario | Nivel de triaje (Regresion Logistica), diagnostico diferencial con los 3 sistemas mas probables (Random Forest), diagnostico especifico mas parecido (similitud TF-IDF) y lectura de signos vitales por especie. |
| `GET /triaje/metricas` | Veterinario | Exactitud, matriz de confusion, acierto top-3 del diferencial y aporte de los signos vitales, medidos con casos no vistos. |
| `POST /recomendaciones` | Vendedor | Ranking de productos: contenido TF-IDF + filtrado colaborativo item-item sobre las ventas + reglas de asociacion para explicar cada sugerencia. |

Campos clinicos aceptados: `especie` (Perro, Gato, Ave, Conejo, Exotico), `edad`, `peso`, `temperatura`,
`frecuencia_cardiaca` / `frecuenciaCardiaca`, `frecuencia_respiratoria` / `frecuenciaRespiratoria`, `sintomas`.
Un signo vital muy fuera del rango de la especie eleva la prioridad (nunca la baja).

Reentrenar tras cambiar el dataset (`train_model.py`) y comprobar:

```bash
py -3 train_model.py     # genera modelo_triaje_clinico.pkl y metricas_modelo.json
py -3 test_predict.py    # pruebas del triaje y del recomendador
```

Los signos vitales de entrenamiento son sinteticos (ver la nota en `train_model.py`); las metricas
miden coherencia con ese dataset, no sustituyen una validacion con historias clinicas reales.

### Reentrenar con historias clinicas reales

```powershell
.\reentrenar.ps1        # exportar_casos_reales.py + train_model.py
```

1. `exportar_casos_reales.py` lee de PostgreSQL las consultas FINALIZADAS (`DB_HOST`, `DB_PORT`, `DB_NAME`,
   `DB_USER`, `DB_PASSWORD`) y escribe `casos_reales.csv`. Las etiquetas son la urgencia y el diagnostico que
   confirma el veterinario al finalizar el triaje; los signos vitales son los medidos en la consulta.
   No se usa `diagnosticos_ia` (son predicciones del propio modelo). El CSV no se versiona.
2. `train_model.py` suma esos casos al entrenamiento (sin aumento sintetico) y, desde 20 casos, reserva
   un 20 % para medir `casos_reales.accuracy` en `metricas_modelo.json`. `--sin-datos-reales` lo desactiva.
3. `app.py` detecta el `.pkl` nuevo y lo carga sin reiniciar.

En Docker: `docker compose exec chatbot sh -c "python exportar_casos_reales.py && python train_model.py"`
(el modelo reentrenado vive en el contenedor; para conservarlo al reconstruir, reentrena en local y vuelve
a construir la imagen).
El recomendador no necesita entrenamiento: se ajusta en cada llamada con las ventas que envia Spring.
