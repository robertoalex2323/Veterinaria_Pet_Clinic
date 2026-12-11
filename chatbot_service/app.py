import os
import json
import random
import re
import unicodedata
import urllib.error
import urllib.request
import uuid
from collections import defaultdict, deque
from datetime import datetime, timezone

from dotenv import load_dotenv
from flask import Flask, jsonify, request
from flask_cors import CORS
import joblib
import numpy as np

from ml_features import alertas_signos_vitales, construir_registro
import recomendador
import triaje_chat


BASE_DIR = os.path.dirname(os.path.abspath(__file__))
load_dotenv(os.path.join(BASE_DIR, ".env"))

app = Flask(__name__)
CORS(app, resources={r"/*": {"origins": os.getenv("CHATBOT_ALLOWED_ORIGINS", "http://localhost:8080")}})


SMILE = "\U0001F60A"
PAWS = "\U0001F43E"
DOG = "\U0001F436"
CAT = "\U0001F431"
SYRINGE = "\U0001F489"
BATH = "\U0001F6C1"
WARNING = "\u26A0\uFE0F"

SYSTEM_PROMPT = """
Eres el asistente virtual profesional de Veterinaria Pet Clinic.
Atiendes como una recepcionista veterinaria experta: natural, empatica, clara y contextual.
Tu objetivo es orientar, recopilar datos utiles y derivar a atencion veterinaria cuando corresponda.

Capacidades:
- Orientas sobre vacunas, desparasitacion, alimentacion, esterilizacion, banos, grooming, horarios, mascotas y citas.
- Si el usuario quiere una cita, recopilas nombre del cliente, mascota, fecha u horario y motivo de consulta.
- Si faltan datos, preguntas solo lo necesario.
- Usas el historial reciente y los datos recordados de la sesion para no pedir lo mismo dos veces.

Reglas clinicas:
- No inventes diagnosticos medicos definitivos.
- No indiques medicamentos, dosis ni tratamientos sin evaluacion veterinaria.
- En convulsiones, intoxicacion, sangrado, dificultad respiratoria, atropello, desmayo, dolor intenso o colapso, recomienda atencion veterinaria inmediata.

Estilo:
- Responde en espanol, con tono calido, profesional y breve.
- Suena humano, no robotico.
- Maximo 3 oraciones cortas, salvo que el usuario pida detalle.
- Usa emojis con moderacion.
- No digas que una cita ya quedo registrada en el sistema; solo ayuda a coordinarla.
""".strip()


GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "").strip()
if GEMINI_API_KEY == "tu_api_key_de_gemini":
    GEMINI_API_KEY = ""
GEMINI_MODEL = os.getenv("GEMINI_MODEL", "gemini-2.0-flash").strip()
GEMINI_TEMPERATURE = float(os.getenv("GEMINI_TEMPERATURE", "0.8"))
GEMINI_TIMEOUT = int(os.getenv("GEMINI_TIMEOUT", "20"))
GEMINI_MAX_OUTPUT_TOKENS = int(os.getenv("GEMINI_MAX_OUTPUT_TOKENS", "220"))
SPRING_BASE_URL = os.getenv("SPRING_BASE_URL", "http://localhost:8080").rstrip("/")
# Token compartido con Spring (cabecera X-Chatbot-Token) para /api/chatbot/resumen, /mensajes e /historial.
CHATBOT_API_TOKEN = os.getenv("CHATBOT_API_TOKEN", "").strip()


def spring_headers(extra=None):
    headers = {"Accept": "application/json", "X-Chatbot-Token": CHATBOT_API_TOKEN}
    if extra:
        headers.update(extra)
    return headers


def parse_history_limit(value):
    text = str(value or "10").strip().lower()
    if text in {"0", "libre", "unlimited", "ilimitado", "none", "sin_limite"}:
        return None

    try:
        limit = int(text)
    except ValueError:
        return 10

    return max(limit, 2)


MAX_HISTORY_MESSAGES = parse_history_limit(os.getenv("CHATBOT_HISTORY_LIMIT", "10"))

chat_histories = defaultdict(lambda: deque(maxlen=MAX_HISTORY_MESSAGES))
session_memory = defaultdict(dict)
APP_VERSION = "2026-12-09-triaje-v2-recomendador"

ML_MODEL_PATH = os.path.join(BASE_DIR, "modelo_triaje_clinico.pkl")
METRICS_PATH = os.path.join(BASE_DIR, "metricas_modelo.json")

ml_bundle = None
ml_metadata = {}
_ml_mtime = None


def cargar_modelo_ml():
    """
    Carga (o recarga) modelo_triaje_clinico.pkl. Se vuelve a llamar antes de cada prediccion y
    solo relee el archivo si cambio su fecha de modificacion: asi, tras reentrenar con
    train_model.py (por ejemplo desde reentrenar.ps1), el servicio usa el modelo nuevo sin reiniciar.
    """
    global ml_bundle, ml_metadata, _ml_mtime
    try:
        mtime = os.path.getmtime(ML_MODEL_PATH)
    except OSError:
        return
    if mtime == _ml_mtime:
        return
    _ml_mtime = mtime
    try:
        cargado = joblib.load(ML_MODEL_PATH)
        if "triaje" in cargado and "diferencial" in cargado:
            ml_bundle = cargado
            ml_metadata = cargado.get("metadata", {})
            app.logger.info("Modelos de triaje y diferencial cargados (%s): %s",
                            ml_metadata.get("timestamp"), ML_MODEL_PATH)
        else:
            app.logger.warning("modelo_triaje_clinico.pkl tiene un formato antiguo: ejecuta 'py -3 train_model.py'.")
    except Exception as ml_err:
        # Se conserva el modelo anterior (si lo habia) para no dejar el servicio sin triaje.
        app.logger.warning("No se pudo cargar modelo Scikit-learn: %s", ml_err)


cargar_modelo_ml()


INTENT_KEYWORDS = {
    "emergency": (
        "emergencia", "urgencia", "convulsion", "convulsiona", "sangra", "sangrado",
        "no respira", "ahoga", "intoxic", "veneno", "atropell", "desmayo",
        "no se levanta", "dolor intenso", "respirar", "atropello", "colapso",
        "atropellado", "atropellada", "atropellaron", "intoxicado", "intoxicada", "intoxicacion",
        "envenenado", "envenenada", "convulsiones", "convulsionando", "sangrando", "no responde",
        "se desmayo", "desmayado", "desmayada",
    ),
    "appointment": (
        "cita", "agendar", "agenda", "reservar", "reserva", "manana", "tarde",
        "noche", "hoy", "consulta", "turno", "lunes", "martes", "miercoles",
        "jueves", "viernes", "sabado", "domingo",
    ),
    "vaccines": ("vacuna", "vacunas", "vacunacion", "rabia", "parvovirus", "triple"),
    "baths": ("bano", "banos", "banio", "banios", "peluqueria", "grooming"),
    "deworming": ("desparasitar", "desparasitacion", "parasito", "pulga", "garrapata"),
    "sterilization": ("esterilizar", "esterilizacion", "castrar", "castracion"),
    "system_data": ("cuantas citas", "citas hay", "mascotas registradas", "clientes existen", "clientes registrados", "resumen del sistema"),
    "hours": ("horario", "hora", "atienden", "abren", "cierran"),
    "feeding": ("alimento", "alimentacion", "comida", "croquetas", "dieta", "comer"),
    "symptoms": (
        "no come", "no quiere comer", "vomita", "vomito", "diarrea", "decaido",
        "tos", "cojea", "dolor", "fiebre", "sangre", "heces", "temblor",
        "rasca", "picazon", "picor",
        "vomitos", "vomitando", "devuelve", "golpe", "golpeo", "golpeado", "golpeada", "se cayo",
        "caida", "herida", "herido", "lastimado", "lastimada", "se lastimo", "mordido", "mordida",
        "accidente", "renguea", "no camina", "no puede caminar", "no se puede parar",
        "no puede pararse", "no tiene fuerza", "no tiene fuerzas", "sin fuerzas", "no anda",
    ),
    "pets": ("perro", "perros", "perrito", "perritos", "gato", "gatos", "gatito", "gatitos", "conejo", "hamster", "cobayo"),
    "greeting": ("hola", "buenos dias", "buenas tardes", "buenas noches"),
    "thanks": ("gracias", "muchas gracias", "te agradezco"),
    "farewell": ("adios", "chau", "hasta luego", "nos vemos"),
}

RESPONSE_BANK = {
    "greeting": [
        f"Hola {SMILE} Bienvenido a Veterinaria Pet Clinic. Cuentame, en que puedo ayudarte hoy con tu mascota?",
        f"Hola, que gusto atenderte {SMILE}. Puedo ayudarte con citas, vacunas, banos, horarios o cuidados para tu mascota.",
        f"Hola {PAWS} Soy el asistente de Pet Clinic. Dime que necesita tu mascota y te oriento con gusto.",
    ],
    "general": [
        f"Claro {SMILE}. Para ayudarte mejor, cuentame si tu consulta es sobre una cita, vacunas, banos, alimentacion o algun sintoma.",
        "Entiendo. Dame un poquito mas de detalle sobre tu mascota y lo que esta pasando, asi puedo orientarte mejor.",
        f"Con gusto te ayudo {PAWS}. Puedes preguntarme por horarios, servicios, citas o cuidados basicos.",
    ],
    "appointment": [
        f"Claro, te ayudo a coordinar la cita {SMILE}. Indicame nombre del cliente, tipo de mascota, horario de preferencia y motivo de consulta.",
        "Perfecto, podemos avanzar con la cita. Necesitaria nombre del cliente, mascota, horario aproximado y el motivo de la visita.",
        f"Si deseas agendar, pasame los datos principales {PAWS}: nombre, mascota, dia u horario, y motivo de consulta.",
    ],
    "symptoms": [
        f"Lamento que tu mascota este asi {PAWS}. No puedo dar un diagnostico por chat, pero si no come por mas de 24 horas, vomita, esta muy decaida o tiene dolor, lo mejor es una consulta veterinaria.",
        "Entiendo tu preocupacion. Observa si hay vomitos, diarrea, fiebre, dolor o decaimiento; si empeora o continua, conviene que la revise un veterinario.",
        f"Pobrecito {PAWS}. Puede deberse a varias causas, por eso es mejor no asumir un diagnostico. Si hay signos fuertes o persistentes, agenda una consulta cuanto antes.",
    ],
    "emergency": [
        f"{WARNING} Eso puede ser una emergencia. Si hay convulsiones, sangrado, intoxicacion, dificultad para respirar o no puede levantarse, llevalo a una veterinaria de inmediato.",
        "Lamento mucho que esten pasando por eso. Por los signos que mencionas, lo mas seguro es buscar atencion veterinaria urgente.",
    ],
    "vaccines": [
        f"Muy buena decision cuidar sus vacunas {SYRINGE}. El calendario depende de edad, especie e historial; si tienes su cartilla, podemos revisar que refuerzos necesita.",
        "Las vacunas ayudan a prevenir enfermedades importantes. Para orientarte bien, dime si es perro o gato y que edad tiene.",
    ],
    "baths": [
        f"Si, podemos orientarte con banos y cuidado de higiene {BATH}. Si tiene picazon, irritacion o mal olor fuerte, conviene revisarlo antes para cuidar su piel.",
        "Para banos, lo ideal es usar productos aptos para mascotas. La frecuencia depende del pelaje, piel y rutina de tu mascota.",
    ],
    "deworming": [
        "La desparasitacion es importante y debe ajustarse a edad, peso y especie. Lo ideal es indicarla con esos datos para evitar dosis incorrectas.",
        f"Podemos orientarte con desparasitacion interna y externa {PAWS}. Dime que mascota tienes y su peso aproximado.",
    ],
    "sterilization": [
        "La esterilizacion puede ayudar a prevenir camadas no planificadas y algunos problemas de salud. Para orientarte mejor, dime si es perro o gato, su edad y si ya tuvo alguna evaluacion veterinaria.",
        "Podemos ayudarte a coordinar una evaluacion para esterilizacion. Lo ideal es revisar edad, peso, estado general y vacunas antes de programarla.",
    ],
    "system_data": [
        "Puedo revisar el resumen del sistema si Spring Boot esta encendido. Dame un momento y te comparto solo los datos disponibles.",
    ],
    "hours": [
        f"Con gusto {SMILE}. Nuestro horario habitual es de lunes a sabado de 8:00 a.m. a 22:00 p.m.",
        "Atendemos normalmente de lunes a sabado de 8:00 a.m. a 22:00 p.m. Si es una urgencia, conviene comunicarse directamente con la clinica veterinaria.",
    ],
    "feeding": [
        "La alimentacion depende de especie, edad, peso y salud. En general, evita chocolate, cebolla, uvas, huesos cocidos y comida muy condimentada.",
        "Con gusto te oriento. Dime si es perro, gato u otra mascota, su edad aproximada y si tiene algun problema de salud.",
    ],
    "pets": [
        f"Claro {DOG}{CAT}. Atendemos perros, gatos y otras mascotas pequenas. Podemos ayudarte con consultas, vacunas, banos y desparasitacion.",
        "Si, trabajamos con mascotas comunes como perros y gatos. Dime que mascota tienes y que necesitas para orientarte mejor.",
    ],
    "thanks": [
        f"Con mucho gusto {SMILE}. Estoy aqui para ayudarte cuando necesites orientacion para tu mascota.",
        "De nada. Espero que tu mascota este muy bien; si tienes otra consulta, cuentame con confianza.",
    ],
    "farewell": [
        f"Hasta luego {SMILE}. Gracias por comunicarte con Veterinaria Pet Clinic.",
        "Nos vemos. Si notas algun signo preocupante en tu mascota, recuerda que lo mejor es una revision veterinaria.",
    ],
}


def normalize_text(text):
    normalized = unicodedata.normalize("NFD", text)
    without_accents = "".join(char for char in normalized if unicodedata.category(char) != "Mn")
    return without_accents.lower()


def get_session_id(payload):
    session_id = str(payload.get("session_id", "")).strip()
    return session_id or str(uuid.uuid4())


def get_spring_json(path):
    url = f"{SPRING_BASE_URL}{path}"
    spring_request = urllib.request.Request(url, headers=spring_headers())
    try:
        with urllib.request.urlopen(spring_request, timeout=3) as response:
            return json.loads(response.read().decode("utf-8"))
    except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, ValueError):
        return None


def extract_session_facts(message):
    facts = {}
    name_match = re.search(r"\b(?:me llamo|soy|mi nombre es)\s+([A-Za-zÁÉÍÓÚáéíóúÑñ]{3,})", message, re.IGNORECASE)
    pet_match = re.search(r"\b(?:mi mascota se llama|mi perro se llama|mi gato se llama|se llama)\s+([A-Za-zÁÉÍÓÚáéíóúÑñ]{2,})", message, re.IGNORECASE)
    reason_match = re.search(r"\b(?:motivo|consulta|porque|por que)\s+(.+)$", message, re.IGNORECASE)

    if name_match:
        facts["cliente"] = name_match.group(1).strip().title()
    if pet_match:
        facts["mascota_nombre"] = pet_match.group(1).strip().title()
    if reason_match and len(reason_match.group(1).strip()) >= 4:
        facts["motivo"] = reason_match.group(1).strip()

    normalized = normalize_text(message)
    pet_type = re.search(r"\b(perro|perrito|gato|gatito|conejo|hamster|cobayo)\b", normalized)
    if pet_type:
        facts["mascota_tipo"] = pet_type.group(1)

    # Especie con la clasificacion del modelo de triaje y edad: se recuerdan para los mensajes siguientes
    especie = triaje_chat.detectar_especie(normalized)
    if especie:
        facts["especie"] = especie
    edad = triaje_chat.extraer_hechos(normalized).get("edad")
    if edad is not None:
        facts["edad"] = edad

    return facts


def update_session_memory(session_id, message):
    facts = extract_session_facts(message)
    if facts:
        session_memory[session_id].update(facts)


def serialize_memory(session_id):
    memory = session_memory.get(session_id, {})
    if not memory:
        return "Sin datos recordados."

    labels = {
        "cliente": "Cliente",
        "mascota_nombre": "Nombre de mascota",
        "mascota_tipo": "Tipo de mascota",
        "motivo": "Motivo",
        "especie": "Especie",
        "edad": "Edad (anios)",
    }
    return "\n".join(f"{labels.get(key, key)}: {value}" for key, value in memory.items())


def looks_like_appointment_data(normalized_message):
    has_pet = any(pet in normalized_message for pet in ("perro", "gato", "conejo", "hamster", "cobayo"))
    has_time = any(
        time in normalized_message
        for time in (
            "manana", "tarde", "noche", "hoy", "lunes", "martes", "miercoles",
            "jueves", "viernes", "sabado", "domingo",
        )
    )
    has_name_like_word = bool(re.search(r"\b[a-zA-Z]{3,}\b", normalized_message))
    return has_pet and has_time and has_name_like_word


def contains_keyword(text, keyword):
    if " " in keyword:
        return keyword in text

    return re.search(rf"\b{re.escape(keyword)}\b", text) is not None


def has_intent_keyword(normalized_message, intent):
    return any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS[intent])


def has_any_keyword(normalized_message, keywords):
    return any(contains_keyword(normalized_message, keyword) for keyword in keywords)


def detect_species(normalized_message):
    """Nombre de la especie para redactar respuestas ("perro", "conejo", "mascota exotica"...)."""
    especie = triaje_chat.detectar_especie(normalized_message)
    return triaje_chat.NOMBRE_ESPECIE.get(especie, "mascota")


def contextual_response(message, intent):
    normalized_message = normalize_text(message)
    species = detect_species(normalized_message)

    mentions_vaccine = has_intent_keyword(normalized_message, "vaccines")
    mentions_symptom = has_intent_keyword(normalized_message, "symptoms")
    mentions_diarrhea = has_any_keyword(normalized_message, ("diarrea", "heces blandas", "heces liquidas"))
    mentions_vomit = has_any_keyword(normalized_message, ("vomita", "vomito", "vomitos"))
    mentions_not_eating = has_any_keyword(normalized_message, ("no come", "no quiere comer", "sin apetito"))

    if mentions_vaccine and mentions_symptom:
        if mentions_diarrhea:
            return (
                f"Si tu {species} tiene diarrea, no conviene elegir una vacuna por chat ni vacunarlo mientras esta enfermo. "
                "Primero debe evaluarlo un veterinario para descartar infeccion, parasitos, alimento en mal estado u otra causa. "
                "Cuanto tiempo lleva con diarrea y ha vomitado, tiene sangre en las heces o esta decaido?"
            )
        return (
            f"Si tu {species} tiene sintomas, lo mas prudente es revisarlo antes de vacunar. "
            "Las vacunas se aplican cuando la mascota esta clinicamente estable. "
            "Cuanto tiempo lleva asi y que signos notas exactamente?"
        )

    if intent == "symptoms":
        if mentions_diarrhea and mentions_vomit:
            return (
                f"Entiendo, diarrea y vomitos juntos pueden deshidratar rapido a tu {species}. "
                "No le des medicamentos humanos; ofrece agua en pequenas cantidades y agenda una revision cuanto antes. "
                "Hay sangre, fiebre, decaimiento fuerte o es cachorro?"
            )
        if mentions_diarrhea:
            return (
                f"Entiendo. En un {species}, la diarrea puede deberse a cambio de alimento, parasitos, infeccion o algo que comio. "
                "Si dura mas de 24 horas, hay sangre, vomitos o decaimiento, conviene evaluarlo hoy. "
                "Desde cuando empezo y que edad tiene?"
            )
        if mentions_not_eating:
            return (
                f"Entiendo tu preocupacion. Si tu {species} no come, necesito saber desde cuando, si toma agua y si hay vomitos, diarrea o decaimiento. "
                "Si lleva mas de 24 horas sin comer o esta muy apagado, lo mejor es consulta veterinaria."
            )

    if intent == "vaccines":
        if species == "perro":
            return (
                "Para perros, las vacunas suelen organizarse segun edad, cartilla y refuerzos: multiple canina y rabia son referencias comunes. "
                "Para decirte cual corresponde, necesito edad, si ya tiene cartilla y cuando fue su ultima vacuna."
            )
        if species == "gato":
            return (
                "Para gatos, el plan depende de edad, estilo de vida y cartilla; suelen considerarse triple felina y rabia segun evaluacion. "
                "Dime su edad y si vive solo en casa o tambien sale."
            )

    return None


def detect_intent(message, history):
    normalized_message = normalize_text(message)
    words = re.findall(r"[a-zA-Z]+", normalized_message)
    is_short_message = len(words) <= 2

    immediate_intents = (
        "emergency", "symptoms", "greeting", "thanks", "farewell",
    )
    for intent in immediate_intents:
        if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS[intent]):
            return intent

    if any(keyword in normalized_message for keyword in INTENT_KEYWORDS["system_data"]):
        return "system_data"

    if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS["appointment"]):
        return "appointment"

    if looks_like_appointment_data(normalized_message):
        return "appointment"

    service_intents = ("vaccines", "baths", "deworming", "feeding")
    for intent in service_intents:
        if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS[intent]):
            return intent

    if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS["sterilization"]):
        return "sterilization"

    if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS["pets"]):
        return "pets"

    if any(contains_keyword(normalized_message, keyword) for keyword in INTENT_KEYWORDS["hours"]):
        return "hours"

    if not is_short_message and history:
        last_assistant = next(
            (item["content"] for item in reversed(history) if item.get("role") == "assistant"),
            "",
        )
        if "motivo de consulta" in normalize_text(last_assistant):
            return "appointment"

    return "general"


def serialize_history(history):
    if not history:
        return "Sin historial previo."

    lines = []
    for item in history:
        speaker = "Usuario" if item["role"] == "user" else "Asistente"
        lines.append(f"{speaker}: {item['content']}")

    return "\n".join(lines)


def build_triage_prompt(triaje):
    """
    Bloque del prompt con el triaje ya decidido por el modelo y las reglas clinicas. Gemini solo
    redacta: no puede cambiar el nivel (el nivel se muestra aparte, encima de su texto).
    """
    if not triaje:
        return ""
    motivos = "; ".join(triaje.get("motivos_relato") or []) or "sintomas descritos"
    recomendaciones = "; ".join(triaje.get("recomendaciones", [])[:3])
    return f"""

EVALUACION DE TRIAJE DEL SISTEMA (decidida por el modelo clinico y reglas de seguridad; es obligatoria):
Nivel: {triaje['nivel_titulo']}
Motivos: {motivos}
Datos del paciente: {triaje.get('datos_paciente') or 'no especificados'}
Recomendaciones del protocolo: {recomendaciones}

Reglas para esta respuesta:
- Tu respuesta debe ser coherente con ese nivel. No lo cambies, no lo minimices ni digas que es leve o que puede esperar si el nivel es de emergencia o urgencia.
- No repitas el titulo del nivel (ya se muestra al usuario) ni menciones porcentajes.
- Explica en 2 o 3 oraciones que hacer ahora y que vigilar mientras llega a la clinica, usando los datos del paciente.
- No des diagnosticos definitivos, medicamentos ni dosis.""".rstrip()


def build_user_prompt(message, intent, history, session_id, triaje=None):
    return f"""
Datos recordados de esta sesion:
{serialize_memory(session_id)}

Historial reciente:
{serialize_history(history)}

Intencion detectada: {intent}
Mensaje actual del usuario: {message}

Responde como recepcionista veterinaria de Pet Clinic. Mantente natural, breve y util.
Si el usuario esta dando datos para una cita, interpreta nombre, mascota, dia u horario y pregunta solo el dato que falte.{build_triage_prompt(triaje)}
""".strip()


def generate_with_gemini(message, intent, history, session_id, triaje=None):
    if not GEMINI_API_KEY:
        return None

    url = (
        "https://generativelanguage.googleapis.com/v1beta/models/"
        f"{GEMINI_MODEL}:generateContent?key={GEMINI_API_KEY}"
    )
    payload = {
        "systemInstruction": {
            "parts": [{"text": SYSTEM_PROMPT}]
        },
        "contents": [
            {
                "role": "user",
                "parts": [{"text": build_user_prompt(message, intent, history, session_id, triaje)}],
            }
        ],
        "generationConfig": {
            # Con triaje la respuesta debe ser predecible: menos temperatura
            "temperature": min(GEMINI_TEMPERATURE, 0.3) if triaje else GEMINI_TEMPERATURE,
            "maxOutputTokens": GEMINI_MAX_OUTPUT_TOKENS,
        },
    }
    request_data = json.dumps(payload).encode("utf-8")
    gemini_request = urllib.request.Request(
        url,
        data=request_data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )

    try:
        with urllib.request.urlopen(gemini_request, timeout=GEMINI_TIMEOUT) as response:
            data = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        app.logger.warning("Gemini no respondio correctamente. HTTP %s", error.code)
        return None
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        app.logger.warning("Gemini no disponible: %s", error)
        return None

    candidates = data.get("candidates", [])
    if not candidates:
        return None

    parts = candidates[0].get("content", {}).get("parts", [])
    text = "\n".join(part.get("text", "") for part in parts).strip()
    return text or None


def extract_appointment_details(message):
    normalized = normalize_text(message)
    details = []
    pet_match = re.search(r"\b(perro|perrito|gato|gatito|conejo|hamster|cobayo)\b", normalized)
    time_match = re.search(
        r"\b(manana|tarde|noche|hoy|lunes|martes|miercoles|jueves|viernes|sabado|domingo)\b",
        normalized,
    )
    name_match = re.search(r"\b([A-Z][a-z]{2,})\b", normalize_text(message).title())
    ignored_names = {
        "Perro", "Perrito", "Gato", "Gatito", "Conejo", "Hamster", "Cobayo",
        "Manana", "Tarde", "Noche", "Hoy", "Lunes", "Martes", "Miercoles",
        "Jueves", "Viernes", "Sabado", "Domingo", "Cita", "Consulta", "Agendar",
        "Reservar", "Hola", "Gracias",
    }

    if name_match and name_match.group(1) not in ignored_names:
        details.append(f"cliente {name_match.group(1)}")
    if pet_match:
        details.append(f"mascota {pet_match.group(1)}")
    if time_match:
        details.append(f"horario {time_match.group(1)}")

    return ", ".join(details)


def choose_response(intent, history):
    options = RESPONSE_BANK.get(intent, RESPONSE_BANK["general"])
    last_assistant = next(
        (item["content"] for item in reversed(history or []) if item.get("role") == "assistant"),
        "",
    )
    fresh_options = [option for option in options if option != last_assistant]
    return random.choice(fresh_options or options)


def fallback_response(message, intent, history=None):
    contextual = contextual_response(message, intent)
    if contextual:
        return contextual

    if intent == "emergency":
        return choose_response("emergency", history)

    if intent == "system_data":
        summary = get_spring_json("/api/chatbot/resumen")
        if not summary:
            return "Puedo ayudarte con ese dato, pero ahora no logro conectar con Spring Boot. Verifica que la aplicacion principal este encendida y vuelvo a intentarlo."
        return (
            f"Resumen actual: hoy hay {summary.get('citasHoy', 0)} citas, "
            f"{summary.get('citasPendientes', 0)} citas pendientes, "
            f"{summary.get('mascotas', 0)} mascotas registradas y "
            f"{summary.get('clientes', 0)} clientes registrados."
        )

    if intent == "appointment":
        details = extract_appointment_details(message)
        if details:
            return (
                f"Perfecto {SMILE} Tengo estos datos para coordinar la cita: {details}. Solo faltaria confirmar el motivo de consulta."
            )
        return choose_response("appointment", history)

    if intent in RESPONSE_BANK:
        return choose_response(intent, history)

    return choose_response("general", history)


def save_message(session_id, role, content, intent="", provider="", confianza=None):
    # Cache en memoria RAM local
    chat_histories[session_id].append(
        {
            "role": role,
            "content": content,
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }
    )
    # Persistencia en base de datos PostgreSQL mediante Spring Boot
    try:
        url = f"{SPRING_BASE_URL}/api/chatbot/mensajes"
        payload = {
            "session_id": session_id,
            "role": role,
            "content": content,
            "intent": intent or "",
            "provider": provider or "chatbot",
            "confianza": confianza
        }
        data = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=data,
            headers=spring_headers({"Content-Type": "application/json"}),
            method="POST"
        )
        with urllib.request.urlopen(req, timeout=3) as _:
            pass
    except Exception as exc:
        app.logger.debug("PostgreSQL persistencia no disponible temporalmente: %s", exc)


def get_session_history(session_id):
    # Sincroniza desde PostgreSQL si esta disponible
    try:
        url = f"{SPRING_BASE_URL}/api/chatbot/historial/{session_id}"
        req = urllib.request.Request(url, headers=spring_headers(), method="GET")
        with urllib.request.urlopen(req, timeout=3) as resp:
            mensajes_bd = json.loads(resp.read().decode("utf-8"))
            if mensajes_bd and isinstance(mensajes_bd, list):
                chat_histories[session_id].clear()
                for item in mensajes_bd:
                    chat_histories[session_id].append({
                        "role": item.get("role", "user"),
                        "content": item.get("content", ""),
                        "timestamp": item.get("timestamp")
                    })
                return chat_histories[session_id]
    except Exception as exc:
        app.logger.debug("Historial desde PostgreSQL no disponible: %s", exc)
    return chat_histories[session_id]


NIVELES_TRIAJE = {
    "EMERGENCIA_CRITICA": {
        "titulo": "Emergencia Veterinaria Inmediata (Nivel 1 - Critico)",
        "nombre": "Emergencia critica",
        "color": "danger",
        "orden": 1,
        "recomendaciones": [
            "Trasladar de inmediato a la mascota a Pet Clinic (Piura).",
            "No administrar medicamentos caseros ni forzar la ingesta de agua o comida.",
            "Mantener las vias respiratorias despejadas y evitar movimientos bruscos durante el traslado.",
            "Avisar a recepcion o emergencias para preparar el box clinico.",
        ],
    },
    "URGENCIA_ALTA": {
        "titulo": "Urgencia Veterinaria Prioritaria (Nivel 2 - Naranja)",
        "nombre": "Urgencia alta",
        "color": "warning",
        "orden": 2,
        "recomendaciones": [
            "Acudir a consulta prioritaria en Pet Clinic durante las proximas horas.",
            "Aislar de otros animales si hay sospecha de infeccion viral o vomitos con diarrea.",
            "Monitorear temperatura corporal e hidratacion (cuidado especial con el calor de Piura).",
            "Llevar muestra fecal si el veterinario requiere examen coprologico.",
        ],
    },
    "PRIORIDAD_MEDIA": {
        "titulo": "Atencion Clinica Programada (Nivel 3 - Amarillo)",
        "nombre": "Prioridad media",
        "color": "info",
        "orden": 3,
        "recomendaciones": [
            "Programar cita medica veterinaria para el dia de hoy.",
            "Mantener a la mascota hidratada con agua fresca y en reposo.",
            "Registrar la frecuencia de los sintomas (horario de vomitos o tipo de tos).",
            "Evitar esfuerzos fisicos o banos hasta la evaluacion clinica.",
        ],
    },
    "CONSULTA_GENERAL": {
        "titulo": "Consulta Preventiva / Control General (Nivel 4 - Verde)",
        "nombre": "Consulta general",
        "color": "success",
        "orden": 4,
        "recomendaciones": [
            "Agendar cita en el horario de conveniencia del tutor.",
            "Llevar el carnet de vacunacion y desparasitacion a la consulta.",
            "Consultar por paquetes preventivos y asesoria nutricional.",
            "Revisar regularmente el pelaje para prevencion de pulgas y garrapatas.",
        ],
    },
}

RECOMENDACION_POR_ESPECIE = {
    "Ave": "Trasladar al ave en una jaula pequena cubierta, en ambiente templado y con la minima manipulacion posible.",
    "Conejo": "En conejos, la ausencia de heces o de apetito por mas de 12 horas se considera urgente.",
    "Exotico": "Transportar en su recinto o transportin manteniendo la temperatura adecuada para la especie.",
}

ORDEN_A_NIVEL = {datos["orden"]: nivel for nivel, datos in NIVELES_TRIAJE.items()}


def _escalar_por_signos_vitales(nivel_modelo, gravedad):
    """
    Capa de seguridad clinica: un signo vital muy fuera de rango no puede quedar en un nivel bajo
    aunque el texto parezca leve. Solo sube la prioridad, nunca la baja.
    """
    orden = NIVELES_TRIAJE[nivel_modelo]["orden"]
    if gravedad >= 3:
        orden = min(orden, 2)          # alteracion severa -> al menos Urgencia alta
    elif gravedad >= 2:
        orden = min(orden, 3)          # alteracion marcada -> al menos Prioridad media
    return ORDEN_A_NIVEL[orden]


# Palabras que delatan que un diagnostico de la base es propio de otra especie
# (p. ej. "Plan de Vacunacion del Conejo" no debe sugerirse para un gato).
PALABRAS_ESPECIE = {
    "Perro": ("perro", "canin", "cachorro"),
    "Gato": ("gato", "felin"),
    "Conejo": ("conejo",),
    "Ave": ("ave ", "aves", "aviar", "loro", "psitac", "aerosaculitis"),
    "Exotico": ("cobayo", "hamster", "huron", "reptil", "tortuga", "iguana", "caviae"),
}


def _es_de_otra_especie(diagnostico, especie):
    nombre = normalize_text(diagnostico) + " "
    for otra, palabras in PALABRAS_ESPECIE.items():
        if otra != especie and any(p in nombre for p in palabras):
            return True
    return False


def _diagnosticos_especificos(registro, grupos_probables, nivel=None, por_grupo=2):
    """
    Casos de la base mas parecidos al texto, dentro de cada grupo diferencial probable.
    - Si la especie es conocida y el grupo tiene casos de esa especie, solo se usan esos.
    - Nunca se sugiere un diagnostico cuyo nombre corresponde a otra especie.
    - Se prefiere un caso con la misma gravedad que el nivel de triaje final.
    """
    casos = ml_bundle["casos"]
    consulta = ml_bundle["casos_vectorizador"].transform([registro["sintomas"]])
    similitudes = (ml_bundle["casos_matriz"] @ consulta.T).toarray().ravel()
    especie = registro["especie"]

    resultado = {}
    for grupo, _prob in grupos_probables:
        indices = [i for i, g in enumerate(casos["grupos"]) if g == grupo]
        if especie:
            indices = [i for i in indices if not _es_de_otra_especie(casos["diagnosticos"][i], especie)]
            misma_especie = [i for i in indices if casos["especies"][i] == especie]
            indices = misma_especie or indices
        candidatos = []
        for i in indices:
            puntaje = float(similitudes[i])
            if nivel and casos["niveles"][i] == nivel:
                puntaje += 0.15   # coherente con la gravedad estimada
            candidatos.append((puntaje, float(similitudes[i]), casos["diagnosticos"][i]))
        candidatos.sort(reverse=True)
        vistos, elegidos = set(), []
        for puntaje, sim, diag in candidatos:
            if diag in vistos:
                continue
            vistos.add(diag)
            elegidos.append({"diagnostico": diag, "similitud": round(sim, 3), "puntaje": puntaje})
            if len(elegidos) >= por_grupo:
                break
        resultado[grupo] = elegidos
    return resultado


def predict_triaje_ml(especie, edad, temperatura, sintomas, peso=None,
                      frecuencia_cardiaca=None, frecuencia_respiratoria=None):
    """
    Triaje + diagnostico diferencial con los modelos entrenados (modelo_triaje_clinico.pkl).
    Usa el texto de sintomas, la especie, edad, peso y los signos vitales numericos.
    """
    cargar_modelo_ml()
    if ml_bundle is None:
        return None

    try:
        registro = construir_registro(especie, edad, peso, temperatura,
                                      frecuencia_cardiaca, frecuencia_respiratoria, sintomas)

        # 1) Nivel de triaje
        triaje = ml_bundle["triaje"]
        probas = triaje.predict_proba([registro])[0]
        clases = [str(c) for c in triaje.classes_]
        idx = int(np.argmax(probas))
        nivel_modelo = clases[idx]
        confianza = int(round(float(probas[idx]) * 100))

        # 2) Signos vitales frente al rango de la especie (+ capa de seguridad)
        alertas, gravedad = alertas_signos_vitales(registro)
        nivel = _escalar_por_signos_vitales(nivel_modelo, gravedad)
        escalado = nivel != nivel_modelo

        # 3) Diagnostico diferencial: 3 grupos mas probables + casos mas parecidos
        diferencial_modelo = ml_bundle["diferencial"]
        probas_grupo = diferencial_modelo.predict_proba([registro])[0]
        orden = np.argsort(probas_grupo)[::-1][:3]
        grupos_probables = [(str(diferencial_modelo.classes_[i]), float(probas_grupo[i])) for i in orden]
        especificos = _diagnosticos_especificos(registro, grupos_probables, nivel)

        diferencial = []
        mejor = None
        for grupo, prob in grupos_probables:
            sugeridos = especificos.get(grupo, [])
            diferencial.append({
                "grupo": grupo,
                "probabilidad": int(round(prob * 100)),
                "diagnosticos": [s["diagnostico"] for s in sugeridos],
            })
            for s in sugeridos:
                peso_combinado = prob * (0.5 + s["puntaje"])
                if mejor is None or peso_combinado > mejor[0]:
                    mejor = (peso_combinado, s["diagnostico"], grupo)

        datos_nivel = NIVELES_TRIAJE[nivel]
        diagnostico_probable = mejor[1] if mejor else datos_nivel["titulo"]

        # Justificacion construida con lo que realmente uso el modelo
        partes = [f"Prioridad estimada por el modelo: {NIVELES_TRIAJE[nivel_modelo]['nombre']} ({confianza}%)."]
        if alertas:
            lecturas = "; ".join(f"{a['lectura']} ({a['signo'].lower()} {a['valor']}, normal {a['rango']})" for a in alertas)
            partes.append(f"Signos vitales fuera de rango para {registro['especie'].lower()}: {lecturas}.")
        elif any(registro[v] is not None for v in ("temperatura", "frecuencia_cardiaca", "frecuencia_respiratoria")):
            partes.append("Los signos vitales registrados estan dentro del rango normal de la especie.")
        else:
            partes.append("No se registraron signos vitales: la prioridad se basa solo en los sintomas.")
        if escalado:
            partes.append(f"La prioridad se elevo a {datos_nivel['nombre']} por la alteracion de los signos vitales.")
        partes.append("Sistemas mas probables: " + ", ".join(
            f"{d['grupo']} ({d['probabilidad']}%)" for d in diferencial) + ".")

        recomendaciones = list(datos_nivel["recomendaciones"])
        if alertas:
            recomendaciones.insert(0, "Repetir la medicion de " + ", ".join(
                a["signo"].lower() for a in alertas) + " y vigilar su evolucion.")
        if registro["especie"] in RECOMENDACION_POR_ESPECIE:
            recomendaciones.insert(1, RECOMENDACION_POR_ESPECIE[registro["especie"]])

        return {
            "titulo": diagnostico_probable,
            "diagnostico_probable": diagnostico_probable,
            "nivel_triaje": nivel,
            "nivel_titulo": datos_nivel["titulo"],
            "nivel_modelo": nivel_modelo,
            "escalado_por_signos_vitales": escalado,
            "color_triaje": datos_nivel["color"],
            "confianza": confianza,
            "probabilidades": {c: int(round(float(p) * 100)) for c, p in zip(clases, probas)},
            "justificacion": " ".join(partes),
            "recomendaciones": recomendaciones[:5],
            "diferencial": diferencial,
            "signos_vitales": alertas,
            "especie_modelo": registro["especie"] or None,
            "provider": "scikit-learn-ml",
            "modelo": "modelo_triaje_clinico.pkl",
        }
    except Exception as exc:
        app.logger.warning("Error en prediccion con modelo ML: %s", exc)
        return None


# ---------------------------------------------------------------------------------------------
# Triaje conversacional (ver triaje_chat.py)
#   1. Si faltan datos que cambian la urgencia (frecuencia, fuerzas para caminar, golpe o
#      enfermedad, especie, edad, duracion) se preguntan una vez, salvo que ya sea urgente.
#   2. El modelo ML estima el nivel con todo el relato del episodio + especie y edad recordadas.
#   3. Las reglas clinicas del relato solo pueden subir ese nivel.
#   4. Gemini recibe el nivel decidido y solo redacta; el nivel y el aviso se muestran siempre.
# ---------------------------------------------------------------------------------------------

# Episodio de triaje por sesion: {"textos", "hechos", "preguntado", "pendiente", "ultimas_preguntas"}
triaje_sesiones = {}

AVISO_NIVEL = {
    "EMERGENCIA_CRITICA": (f"{WARNING} Lleva a tu mascota a la clinica de inmediato. "
                           "No esperes a que mejore ni le des medicamentos caseros."),
    "URGENCIA_ALTA": f"{WARNING} Necesita atencion veterinaria en las proximas horas; no lo dejes para manana.",
}
RECOMENDACION_TRAUMA = ("Mantenerlo quieto y trasladarlo sobre una superficie firme, sin manipular la zona "
                        "lastimada: tras un golpe puede haber lesiones internas aunque se vea bien.")


def _triaje_por_reglas(orden_minimo):
    """Triaje cuando el modelo ML no esta disponible: nivel de las reglas o, sin ellas, prioridad media."""
    nivel = ORDEN_A_NIVEL[min(orden_minimo or 3, 3)]
    datos = NIVELES_TRIAJE[nivel]
    return {
        "nivel_triaje": nivel,
        "nivel_titulo": datos["titulo"],
        "color_triaje": datos["color"],
        "confianza": None,
        "justificacion": "Prioridad estimada con las reglas clinicas del asistente (modelo ML no disponible).",
        "recomendaciones": list(datos["recomendaciones"]),
        "provider": "reglas-triaje",
    }


def aplicar_reglas_triaje(ml, orden_minimo, motivos, especie):
    """Combina la prediccion del modelo con las reglas del relato: las reglas solo suben la prioridad."""
    triaje = ml if ml else _triaje_por_reglas(orden_minimo)
    triaje["motivos_relato"] = motivos
    triaje["escalado_por_relato"] = False
    if ml and orden_minimo and orden_minimo < NIVELES_TRIAJE[ml["nivel_triaje"]]["orden"]:
        nivel = ORDEN_A_NIVEL[orden_minimo]
        datos = NIVELES_TRIAJE[nivel]
        triaje.update(nivel_triaje=nivel, nivel_titulo=datos["titulo"], color_triaje=datos["color"],
                      escalado_por_relato=True)
        triaje["justificacion"] += f" La prioridad se elevo a {datos['nombre']} por: {'; '.join(motivos)}."
        recomendaciones = list(datos["recomendaciones"])
        if especie in RECOMENDACION_POR_ESPECIE:
            recomendaciones.insert(1, RECOMENDACION_POR_ESPECIE[especie])
        triaje["recomendaciones"] = recomendaciones[:5]
    return triaje


def componer_preguntas(claves):
    lineas = [f"Entiendo tu preocupacion {PAWS}. Para estimar bien la urgencia necesito unos datos:"]
    lineas += [f"{i}. {triaje_chat.PREGUNTAS[clave]}" for i, clave in enumerate(claves, 1)]
    lineas.append("Si mientras tanto empeora (no se levanta, respira con dificultad, convulsiona o sangra), "
                  "llevalo a la clinica de inmediato.")
    return "\n".join(lineas)


def componer_respuesta_triaje(triaje, texto_gemini):
    """El nivel y el aviso los fija el sistema; Gemini (si responde) solo aporta la explicacion."""
    nivel = triaje["nivel_triaje"]
    partes = [f"{PAWS} Evaluacion de triaje: {triaje['nivel_titulo']}"]
    if nivel in AVISO_NIVEL:
        partes.append(AVISO_NIVEL[nivel])
    if texto_gemini:
        partes.append(texto_gemini)
    else:
        if triaje.get("motivos_relato"):
            partes.append("Lo que mas pesa en esta evaluacion: " + "; ".join(triaje["motivos_relato"]) + ".")
        partes.append("Que hacer ahora:\n" + "\n".join(f"- {r}" for r in triaje["recomendaciones"][:3]))
        if nivel != "EMERGENCIA_CRITICA":
            partes.append("¿Quieres que coordinemos una cita prioritaria?")
    partes.append("Esta es una orientacion inicial, no reemplaza la evaluacion del veterinario.")
    return "\n\n".join(partes)


def continua_triaje(episodio, intent, hechos, especie_nueva, normalized_message):
    """Si hay preguntas de triaje pendientes, decide si el mensaje es la respuesta a ellas."""
    if not episodio or not episodio.get("pendiente"):
        return False
    if hechos or especie_nueva or intent in ("symptoms", "emergency"):
        return True
    return intent in ("general", "pets") and len(normalized_message.split()) <= 12


def responder_triaje(message, intent, history, session_id, episodio, hechos):
    """Devuelve (triaje o None si se hicieron preguntas, texto de respuesta, provider)."""
    episodio["textos"].append(message)
    episodio["hechos"] = triaje_chat.combinar_hechos(episodio["hechos"], hechos)
    memoria = session_memory[session_id]
    especie = memoria.get("especie", "")
    if "edad" not in episodio["hechos"] and memoria.get("edad") is not None:
        episodio["hechos"]["edad"] = memoria["edad"]

    relato = " ".join(episodio["textos"])
    texto = normalize_text(relato)
    es_emergencia = has_intent_keyword(texto, "emergency")
    orden, motivos = triaje_chat.evaluar_reglas(episodio["hechos"], especie, texto, es_emergencia)

    # 1. Preguntar lo que falta (una sola ronda; si ya es urgente no se hace esperar al tutor)
    faltan = triaje_chat.preguntas_faltantes(episodio["hechos"], especie, texto)
    if faltan and not episodio["preguntado"] and (orden is None or orden > triaje_chat.URGENCIA_ALTA):
        episodio.update(preguntado=True, pendiente=True, ultimas_preguntas=tuple(faltan))
        return None, componer_preguntas(faltan), "triaje-preguntas"
    episodio.update(pendiente=False, ultimas_preguntas=())

    # 2-3. Modelo ML con todo el relato + reglas que solo suben el nivel
    edad = episodio["hechos"].get("edad")
    ml = predict_triaje_ml(especie, "" if edad is None else edad, "", relato)
    triaje = aplicar_reglas_triaje(ml, orden, motivos, especie)
    triaje["datos_paciente"] = triaje_chat.resumen_hechos(episodio["hechos"], especie)
    if episodio["hechos"].get("causa") == "trauma":
        triaje["recomendaciones"].insert(1, RECOMENDACION_TRAUMA)

    # 4. Gemini redacta con el nivel ya decidido
    texto_gemini = generate_with_gemini(message, intent, history, session_id, triaje)
    provider = triaje["provider"] + ("+gemini" if texto_gemini else "")
    return triaje, componer_respuesta_triaje(triaje, texto_gemini), provider


def build_response(message, session_id):
    update_session_memory(session_id, message)
    history = get_session_history(session_id)
    intent = detect_intent(message, history)
    normalized_message = normalize_text(message)

    episodio = triaje_sesiones.get(session_id)
    hechos = triaje_chat.extraer_hechos(normalized_message, (episodio or {}).get("ultimas_preguntas", ()))
    especie_nueva = triaje_chat.detectar_especie(normalized_message)
    continua = continua_triaje(episodio, intent, hechos, especie_nueva, normalized_message)

    triaje = None
    if intent in ("symptoms", "emergency") or continua:
        if continua and intent not in ("symptoms", "emergency"):
            intent = "symptoms"   # respuesta a las preguntas de triaje
        if episodio is None:
            episodio = triaje_sesiones[session_id] = {
                "textos": [], "hechos": {}, "preguntado": False, "pendiente": False, "ultimas_preguntas": (),
            }
        triaje, response, provider = responder_triaje(message, intent, history, session_id, episodio, hechos)
    else:
        if episodio:
            episodio.update(pendiente=False, ultimas_preguntas=())   # el usuario cambio de tema
        gemini_response = None
        if intent != "system_data":
            gemini_response = generate_with_gemini(message, intent, history, session_id)
        provider = "gemini" if gemini_response else "local-fallback"
        response = gemini_response or fallback_response(message, intent, history)

    save_message(session_id, "user", message, intent=intent, provider="user")
    confianza_valor = triaje.get("confianza") if triaje else None
    save_message(session_id, "assistant", response, intent=intent, provider=provider, confianza=confianza_valor)

    return {
        "response": response,
        "intent": intent,
        "session_id": session_id,
        "history_size": len(chat_histories[session_id]),
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "provider": provider,
        "ml_triaje": triaje,
    }


@app.post("/chat")
def chat():
    payload = request.get_json(silent=True) or {}
    message = str(payload.get("message", "")).strip()
    session_id = get_session_id(payload)

    if not message:
        return jsonify({"error": "El campo 'message' es obligatorio."}), 400

    try:
        return jsonify(build_response(message, session_id))
    except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, ValueError, KeyError) as error:
        app.logger.exception("Error generando respuesta del chatbot")
        intent = detect_intent(message, chat_histories[session_id])
        response = fallback_response(message, intent, chat_histories[session_id])
        save_message(session_id, "user", message)
        save_message(session_id, "assistant", response)

        return jsonify(
            {
                "response": response,
                "intent": intent,
                "session_id": session_id,
                "provider": "local-fallback",
                "warning": str(error),
                "timestamp": datetime.now(timezone.utc).isoformat(),
            }
        )


DIAGNOSTIC_SYSTEM_PROMPT = """
Eres un sistema de apoyo a triaje veterinario para Veterinaria Pet Clinic.
A partir de datos clinicos basicos (especie, edad, temperatura, sintomas) generas una orientacion
preliminar para el personal de recepcion, NUNCA un diagnostico medico definitivo.

Reglas clinicas:
- Usa siempre lenguaje de probabilidad ("posible", "sugiere", "podria tratarse de").
- No indiques medicamentos, dosis ni tratamientos especificos.
- Si los sintomas son compatibles con una emergencia (convulsiones, sangrado, dificultad
  respiratoria, intoxicacion, colapso, no puede levantarse), la confianza debe ser alta (85-98)
  y las recomendaciones deben priorizar atencion veterinaria inmediata.
- Si los datos son insuficientes o muy genericos, usa una confianza baja (40-60) y recomienda
  examen fisico presencial.

Formato de salida:
Responde EXCLUSIVAMENTE con un objeto JSON valido, sin texto adicional, sin backticks ni
comentarios, con exactamente esta forma:
{"titulo": "string corto", "confianza": numero_entre_0_y_100, "justificacion": "string breve", "recomendaciones": ["string", "string", "string"]}
""".strip()


def build_diagnostic_prompt(especie, edad, temperatura, sintomas, datos=None):
    datos = datos or {}
    return f"""
Especie: {especie or "no especificada"}
Edad aproximada (anios): {edad or "no especificada"}
Peso (kg): {datos.get("peso") or "no registrado"}
Temperatura corporal (C): {temperatura or "no registrada"}
Frecuencia cardiaca (lpm): {datos.get("frecuencia_cardiaca") or "no registrada"}
Frecuencia respiratoria (rpm): {datos.get("frecuencia_respiratoria") or "no registrada"}
Sintomas observados: {sintomas}

Genera la orientacion preliminar en el formato JSON indicado.
""".strip()


def normalize_diagnosis(data):
    if not isinstance(data, dict):
        return None

    titulo = str(data.get("titulo") or "").strip()
    justificacion = str(data.get("justificacion") or "").strip()
    recomendaciones_raw = data.get("recomendaciones")

    if not titulo or not justificacion or not isinstance(recomendaciones_raw, list):
        return None

    recomendaciones = [str(item).strip() for item in recomendaciones_raw if str(item).strip()][:4]
    if not recomendaciones:
        return None

    try:
        confianza = int(round(float(data.get("confianza", 65))))
    except (TypeError, ValueError):
        confianza = 65
    confianza = max(30, min(confianza, 98))

    return {
        "titulo": titulo,
        "confianza": confianza,
        "justificacion": justificacion,
        "recomendaciones": recomendaciones,
    }


def generate_diagnosis_with_gemini(especie, edad, temperatura, sintomas, datos=None):
    if not GEMINI_API_KEY:
        return None

    url = (
        "https://generativelanguage.googleapis.com/v1beta/models/"
        f"{GEMINI_MODEL}:generateContent?key={GEMINI_API_KEY}"
    )
    payload = {
        "systemInstruction": {"parts": [{"text": DIAGNOSTIC_SYSTEM_PROMPT}]},
        "contents": [
            {
                "role": "user",
                "parts": [{"text": build_diagnostic_prompt(especie, edad, temperatura, sintomas, datos)}],
            }
        ],
        "generationConfig": {
            "temperature": 0.4,
            "maxOutputTokens": 400,
            "responseMimeType": "application/json",
        },
    }
    request_data = json.dumps(payload).encode("utf-8")
    gemini_request = urllib.request.Request(
        url,
        data=request_data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )

    try:
        with urllib.request.urlopen(gemini_request, timeout=GEMINI_TIMEOUT) as response:
            data = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        app.logger.warning("Gemini no respondio correctamente en diagnostico. HTTP %s", error.code)
        return None
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        app.logger.warning("Gemini no disponible para diagnostico: %s", error)
        return None

    candidates = data.get("candidates", [])
    if not candidates:
        return None

    parts = candidates[0].get("content", {}).get("parts", [])
    text = "\n".join(part.get("text", "") for part in parts).strip()
    if not text:
        return None

    if text.startswith("```"):
        text = re.sub(r"^```(json)?", "", text).strip()
        text = re.sub(r"```$", "", text).strip()

    try:
        parsed = json.loads(text)
    except ValueError:
        app.logger.warning("Gemini devolvio un JSON invalido en diagnostico.")
        return None

    return normalize_diagnosis(parsed)


def diagnosis_fallback(especie, sintomas):
    normalized = normalize_text(sintomas)
    especie_normalizada = normalize_text(especie or "")

    if has_intent_keyword(normalized, "emergency"):
        return {
            "titulo": "Posible cuadro de emergencia",
            "confianza": 92,
            "justificacion": (
                "Los sintomas descritos son compatibles con una urgencia veterinaria y requieren "
                "evaluacion presencial inmediata."
            ),
            "recomendaciones": [
                "Trasladar a la mascota de inmediato a la clinica.",
                "No administrar medicamentos sin indicacion veterinaria.",
                "Avisar al area de emergencias para priorizar la atencion.",
            ],
        }

    if has_any_keyword(normalized, ("vomito", "vomita", "vomitos", "diarrea")):
        es_perro = "perro" in especie_normalizada or "canino" in especie_normalizada
        return {
            "titulo": "Posible Gastroenteritis" + (" (descartar Parvovirus)" if es_perro else ""),
            "confianza": 82 if es_perro else 76,
            "justificacion": (
                "Los sintomas gastrointestinales descritos sugieren inflamacion del tracto "
                "digestivo; en cachorros no vacunados conviene descartar causas infecciosas."
            ),
            "recomendaciones": [
                "Agendar consulta lo antes posible.",
                "Suspender alimento solido por unas horas y mantener hidratacion.",
                "Observar si aparece sangre, fiebre o decaimiento marcado.",
            ],
        }

    if has_any_keyword(normalized, ("cojea", "pata", "hueso", "fractura")):
        return {
            "titulo": "Posible Traumatismo Musculoesqueletico",
            "confianza": 78,
            "justificacion": (
                "La dificultad para apoyar o mover una extremidad sugiere una lesion articular, "
                "muscular u osea."
            ),
            "recomendaciones": [
                "Mantener a la mascota en reposo y evitar que salte o corra.",
                "Agendar evaluacion con radiografia si el signo persiste.",
                "Evitar manipular la zona afectada.",
            ],
        }

    if has_any_keyword(normalized, ("rasca", "picazon", "picor", "pulga", "garrapata")):
        return {
            "titulo": "Posible Dermatitis Alergica o Parasitaria",
            "confianza": 74,
            "justificacion": (
                "El rascado frecuente y las alteraciones en piel suelen asociarse a parasitos "
                "externos o alergias."
            ),
            "recomendaciones": [
                "Revisar el pelaje en busca de pulgas o garrapatas.",
                "Agendar consulta de dermatologia.",
                "Evitar banarlo hasta la evaluacion.",
            ],
        }

    if has_any_keyword(normalized, ("fiebre", "decaido", "decaimiento", "letargo")):
        return {
            "titulo": "Posible Cuadro Infeccioso o Inflamatorio",
            "confianza": 68,
            "justificacion": (
                "La combinacion de fiebre y decaimiento indica una respuesta inmunologica activa "
                "que conviene investigar."
            ),
            "recomendaciones": [
                "Agendar consulta general en las proximas horas.",
                "Controlar la temperatura periodicamente.",
                "Mantener a la mascota hidratada y en reposo.",
            ],
        }

    return {
        "titulo": "Cuadro clinico no concluyente",
        "confianza": 55,
        "justificacion": (
            "Los sintomas descritos son generales; se requiere examen fisico para orientar el "
            "diagnostico."
        ),
        "recomendaciones": [
            "Agendar cita de revision general.",
            "Observar la evolucion durante las proximas horas.",
        ],
    }


COMMON_SYMPTOM_WORDS = {
    "el", "la", "los", "las", "un", "una", "no", "si", "es", "esta", "esto",
    "con", "sin", "de", "del", "en", "por", "para", "mas", "muy", "poco",
    "come", "comer", "vomita", "vomito", "vomitos", "diarrea", "fiebre", "dolor",
    "duele", "tos", "tose", "cojea", "rasca", "pata", "patas", "piel", "pelo",
    "sangre", "heces", "orina", "agua", "apetito", "letargo", "decaido",
    "decaida", "hinchado", "hinchada", "tiene", "presenta", "nota", "temblor",
    "convulsion", "convulsiones", "herida", "mascota", "perro", "gato",
    "desde", "hace", "dias", "dia", "horas", "hoy", "ayer", "come", "toma",
    "respira", "camina", "juega", "duerme", "come", "picazon", "ojos", "oido",
    "oidos", "nariz", "boca", "cola", "estomago", "barriga",
}


def has_repeating_pattern(word):
    length = len(word)
    for unit_len in range(1, length // 2 + 1):
        if length % unit_len != 0:
            continue
        unit = word[:unit_len]
        if unit * (length // unit_len) == word:
            return True
    return False


def looks_like_gibberish(text):
    normalized = normalize_text(text)
    words = re.findall(r"[a-z]+", normalized)
    letters_only = "".join(words)

    if len(letters_only) < 3:
        return True

    if any(word in COMMON_SYMPTOM_WORDS for word in words):
        return False

    most_common_count = max(letters_only.count(ch) for ch in set(letters_only))
    if most_common_count / len(letters_only) > 0.7:
        return True

    if any(len(word) >= 4 and has_repeating_pattern(word) for word in words):
        return True

    keyboard_patterns = ("asdf", "qwer", "zxcv", "wasd", "jkl;")
    if any(pattern in normalized for pattern in keyboard_patterns):
        return True

    vowels = sum(1 for ch in letters_only if ch in "aeiou")
    vowel_ratio = vowels / len(letters_only)
    has_long_consonant_run = re.search(r"[bcdfghjklmnpqrstvwxyz]{4,}", normalized) is not None

    if vowel_ratio < 0.2:
        return True
    if has_long_consonant_run and len(words) <= 2:
        return True

    return False


def leer_datos_clinicos(payload):
    """Campos clinicos del JSON; acepta nombres en snake_case o camelCase (como los envia Spring)."""
    def campo(*nombres):
        for n in nombres:
            valor = payload.get(n)
            if valor is not None and str(valor).strip() != "":
                return str(valor).strip()
        return ""
    return {
        "especie": campo("especie"),
        "edad": campo("edad"),
        "temperatura": campo("temperatura"),
        "sintomas": campo("sintomas"),
        "peso": campo("peso"),
        "frecuencia_cardiaca": campo("frecuencia_cardiaca", "frecuenciaCardiaca"),
        "frecuencia_respiratoria": campo("frecuencia_respiratoria", "frecuenciaRespiratoria"),
    }


@app.post("/diagnostico")
def diagnostico():
    datos = leer_datos_clinicos(request.get_json(silent=True) or {})
    especie, edad, temperatura, sintomas = datos["especie"], datos["edad"], datos["temperatura"], datos["sintomas"]

    if not sintomas:
        return jsonify({"error": "El campo 'sintomas' es obligatorio."}), 400

    if looks_like_gibberish(sintomas):
        return jsonify({
            "titulo": "Descripcion no reconocida",
            "confianza": 0,
            "justificacion": (
                "El texto ingresado en 'Sintomas observados' no parece describir signos "
                "clinicos reales. Vuelve a describir lo que observas en la mascota, por "
                "ejemplo: vomitos, decaimiento, perdida de apetito, cojera, etc."
            ),
            "recomendaciones": [
                "Redacta los sintomas con tus propias palabras.",
                "Evita textos al azar o pruebas de escritura en este campo.",
            ],
            "provider": "validation",
            "timestamp": datetime.now(timezone.utc).isoformat(),
        })

    # 1. Prediccion con los modelos Scikit-learn (.pkl): triaje + diferencial + signos vitales
    ml_result = predict_triaje_ml(especie, edad, temperatura, sintomas, datos["peso"],
                                  datos["frecuencia_cardiaca"], datos["frecuencia_respiratoria"])
    
    # 2. IA generativa (Gemini) si estuviera disponible
    gemini_result = generate_diagnosis_with_gemini(especie, edad, temperatura, sintomas, datos) if GEMINI_API_KEY else None

    if ml_result:
        result = ml_result
        if gemini_result and gemini_result.get("justificacion"):
            result["analisis_adicional"] = gemini_result.get("justificacion")
        provider = "scikit-learn-ml"
    elif gemini_result:
        result = gemini_result
        provider = "gemini"
    else:
        result = diagnosis_fallback(especie, sintomas)
        provider = "local-fallback"

    result["provider"] = provider
    result["timestamp"] = datetime.now(timezone.utc).isoformat()
    return jsonify(result)


@app.get("/triaje/metricas")
def triaje_metricas():
    if os.path.exists(METRICS_PATH):
        try:
            with open(METRICS_PATH, "r", encoding="utf-8") as f:
                return jsonify(json.load(f))
        except Exception as err:
            return jsonify({"error": str(err)}), 500
    return jsonify({"error": "Metricas de modelo no encontradas."}), 404


@app.post("/triaje/predecir")
def triaje_predecir():
    datos = leer_datos_clinicos(request.get_json(silent=True) or {})
    if not datos["sintomas"]:
        return jsonify({"error": "El campo 'sintomas' es obligatorio."}), 400

    # Igual que en /diagnostico: no clasificar textos al azar. Se responde 200 con "error" para que
    # Spring (RestClient) no lo confunda con "servicio no disponible" y el panel muestre el mensaje.
    if looks_like_gibberish(datos["sintomas"]):
        return jsonify({
            "error": ("Los sintomas escritos no parecen describir signos clinicos reales. "
                      "Describe lo que observas (vomitos, decaimiento, cojera, etc.)."),
            "nivel_triaje": None,
            "confianza": 0,
            "provider": "validation",
            "timestamp": datetime.now(timezone.utc).isoformat(),
        })

    resultado = predict_triaje_ml(datos["especie"], datos["edad"], datos["temperatura"], datos["sintomas"],
                                  datos["peso"], datos["frecuencia_cardiaca"], datos["frecuencia_respiratoria"])
    if not resultado:
        resultado = diagnosis_fallback(datos["especie"], datos["sintomas"])
        resultado["provider"] = "fallback"

    return jsonify(resultado)


@app.post("/recomendaciones")
def recomendaciones():
    """
    Recomendador de productos para el Vendedor (ver recomendador.py).
    Spring envia el catalogo, las ventas con su detalle y el perfil de la mascota/cliente.
    """
    payload = request.get_json(silent=True) or {}
    if not isinstance(payload.get("productos"), list):
        return jsonify({"error": "El campo 'productos' (lista) es obligatorio."}), 400
    try:
        resultado = recomendador.recomendar(payload)
    except Exception as exc:
        app.logger.exception("Error en el recomendador")
        return jsonify({"error": f"No se pudo calcular la recomendacion: {exc}"}), 500
    resultado["provider"] = "scikit-learn-recomendador"
    resultado["timestamp"] = datetime.now(timezone.utc).isoformat()
    return jsonify(resultado)


@app.post("/reset")
def reset():
    payload = request.get_json(silent=True) or {}
    session_id = str(payload.get("session_id", "")).strip()

    if session_id:
        chat_histories.pop(session_id, None)
        session_memory.pop(session_id, None)
        triaje_sesiones.pop(session_id, None)

    return jsonify({"status": "ok", "session_id": session_id})


@app.get("/health")
def health():
    cargar_modelo_ml()
    return jsonify(
        {
            "status": "ok",
            "service": "pet-clinic-chatbot",
            "gemini_enabled": bool(GEMINI_API_KEY),
            "model": GEMINI_MODEL if GEMINI_API_KEY else None,
            "history_limit": "unlimited" if MAX_HISTORY_MESSAGES is None else MAX_HISTORY_MESSAGES,
            "spring_base_url": SPRING_BASE_URL,
            "modelo_triaje": bool(ml_bundle),
            "modelo_triaje_entrenado": ml_metadata.get("timestamp"),
            "version": APP_VERSION,
        }
    )


if __name__ == "__main__":
    port = int(os.getenv("PORT", "5000"))
    app.run(host="0.0.0.0", port=port, debug=os.getenv("FLASK_DEBUG") == "1")