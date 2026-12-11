"""
Pruebas de humo del microservicio (modelo de triaje + recomendador).
Uso:  py -3 test_predict.py      (no necesita Spring ni Gemini encendidos)
"""
import os
import sys

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, BASE_DIR)
os.environ["GEMINI_API_KEY"] = ""   # las pruebas no deben depender de la IA generativa

import app  # noqa: E402
import recomendador  # noqa: E402

fallos = []


def comprobar(condicion, mensaje):
    print(("  OK   " if condicion else "  FALLO ") + mensaje)
    if not condicion:
        fallos.append(mensaje)


print("--- MODELO DE TRIAJE ---")
comprobar(app.ml_bundle is not None, "modelos cargados desde modelo_triaje_clinico.pkl")

casos = [
    ("Perro", 3, 39.5, None, None, None, "perro convulsiona repetidamente y no responde", "EMERGENCIA_CRITICA"),
    ("Perro", 0.4, 40.2, None, None, None, "cachorro con vomito y diarrea con sangre fetida, decaido", "URGENCIA_ALTA"),
    ("Perro", 2, 38.5, 12, 90, 20, "vacunacion antirrabica y corte de unas", "CONSULTA_GENERAL"),
    ("Conejo", 3, 38.9, 2.1, 220, 45, "no come ni hace bolitas desde ayer, rechina los dientes, abdomen duro", None),
    ("Ave", 4, None, 0.4, None, None, "loro esponjado respira con la boca abierta y mueve la cola", None),
    ("Exotico", 1, None, 0.9, None, None, "cobayo se rasca mucho, costras y perdida de pelo en el lomo", None),
]
for especie, edad, temp, peso, fc, fr, sintomas, esperado in casos:
    r = app.predict_triaje_ml(especie, edad, temp, sintomas, peso, fc, fr)
    comprobar(r is not None, f"[{especie}] predice: {sintomas[:45]}...")
    if not r:
        continue
    print(f"         nivel={r['nivel_triaje']} ({r['confianza']}%)  probable={r['diagnostico_probable']}")
    print(f"         diferencial={[(d['grupo'], d['probabilidad']) for d in r['diferencial']]}")
    comprobar(len(r["diferencial"]) == 3, f"[{especie}] devuelve 3 grupos diferenciales")
    comprobar(r["especie_modelo"] == especie, f"[{especie}] especie reconocida por el modelo")
    if esperado:
        comprobar(r["nivel_triaje"] == esperado, f"[{especie}] nivel esperado {esperado}")
    if especie in ("Conejo", "Ave"):
        comprobar(app.NIVELES_TRIAJE[r["nivel_triaje"]]["orden"] <= 2, f"[{especie}] cuadro grave queda como urgencia o emergencia")

print("\n--- DIAGNOSTICO ESPECIFICO POR ESPECIE ---")
for especie, sintomas in [("Gato", "control de vacunas"), ("Perro", "control de vacunas"),
                          ("Gato", "vomitos y no come"), ("Conejo", "control y vacunas")]:
    r = app.predict_triaje_ml(especie, 2, None, sintomas)
    sugeridos = [d for g in r["diferencial"] for d in g["diagnosticos"]]
    print(f"         {especie} / {sintomas}: probable={r['diagnostico_probable']}")
    comprobar(not any(app._es_de_otra_especie(d, especie) for d in sugeridos),
              f"[{especie}] no sugiere diagnosticos propios de otra especie")
grave = app.predict_triaje_ml("Perro", 3, 40.5, "vomitos con sangre y diarrea, decaido, no come", 12, 160, 45)
print(f"         perro grave: nivel={grave['nivel_triaje']} probable={grave['diagnostico_probable']}")
comprobar("leve" not in grave["diagnostico_probable"].lower(),
          "un cuadro urgente no se resume con un diagnostico 'leve'")

print("\n--- SIGNOS VITALES ---")
base = "control de rutina, come bien y esta activo"
normal = app.predict_triaje_ml("Gato", 3, 38.6, base, 4.2, 180, 24)
critico = app.predict_triaje_ml("Gato", 3, 41.6, base, 4.2, 290, 70)
print(f"         normal={normal['nivel_triaje']}  con vitales alterados={critico['nivel_triaje']}")
comprobar(not normal["signos_vitales"], "vitales normales no generan alertas")
comprobar(len(critico["signos_vitales"]) == 3, "temperatura, FC y FR alteradas generan 3 alertas")
comprobar(app.NIVELES_TRIAJE[critico["nivel_triaje"]]["orden"] <= 2,
          "vitales severamente alterados elevan la prioridad al menos a Urgencia alta")
ave_normal = app.predict_triaje_ml("Ave", 2, 41.0, base, 0.1, 250, 30)
comprobar(not ave_normal["signos_vitales"], "41 C es normal en un ave (rango por especie)")

print("\n--- ENDPOINTS ---")
with app.app.test_client() as client:
    res = client.post("/diagnostico", json={
        "especie": "Canino", "edad": "2", "temperatura": "39.8", "peso": "18",
        "frecuenciaCardiaca": "150", "frecuenciaRespiratoria": "38",
        "sintomas": "vomito continuo con bilis y dolor fuerte al tocarle la panza",
    })
    d = res.get_json()
    comprobar(res.status_code == 200 and d.get("provider") == "scikit-learn-ml", "/diagnostico responde con el modelo ML")
    comprobar(bool(d.get("signos_vitales")), "/diagnostico lee frecuencias en camelCase (como las envia Spring)")

    res = client.post("/triaje/predecir", json={"especie": "Gato", "temperatura": "38.5", "sintomas": "estornuda y tiene legañas"})
    comprobar(res.status_code == 200 and res.get_json().get("nivel_triaje"), "/triaje/predecir responde")

    res = client.post("/triaje/predecir", json={"especie": "Perro", "sintomas": "asdfasdf qwerty"})
    d = res.get_json()
    comprobar(d.get("error") and not d.get("nivel_triaje") and d.get("provider") == "validation",
              "/triaje/predecir rechaza texto sin sentido (no devuelve nivel ni confianza)")

    m = client.get("/triaje/metricas").get_json()
    comprobar(m.get("diferencial", {}).get("accuracy_top3") is not None, "/triaje/metricas incluye el diferencial")
    print(f"         accuracy triaje={m.get('accuracy')}  top-3 diferencial={m['diferencial']['accuracy_top3']}"
          f"  aporte vitales={m.get('aporte_signos_vitales', {}).get('aporte_puntos')} pts")

print("\n--- TRIAJE EN EL CHAT ---")
import triaje_chat  # noqa: E402

app.SPRING_BASE_URL = "http://127.0.0.1:9"   # sin Spring: historial y guardado fallan rapido
ORDEN = {n: d["orden"] for n, d in app.NIVELES_TRIAJE.items()}


def conversar(sid, *mensajes):
    app.triaje_sesiones.pop(sid, None)
    app.session_memory.pop(sid, None)
    app.chat_histories.pop(sid, None)
    return [app.build_response(m, sid) for m in mensajes]


comprobar(triaje_chat.detectar_especie("mi conejo no come") == "Conejo", "el chat reconoce conejo como especie del modelo")
comprobar(triaje_chat.detectar_especie("mi iguana no come") == "Exotico", "el chat reconoce iguana (Exotico)")
comprobar(triaje_chat.detectar_especie("le di avena y esta cansado") == "", "no confunde 'avena' con ave ni 'cansado' con perro")
h = triaje_chat.extraer_hechos(app.normalize_text("vomitó una sola vez, camina bien, no se golpeó, tiene 4 años, desde ayer"))
comprobar(h == {"frecuencia": "unica", "movilidad": "normal", "causa": "enfermedad", "duracion_horas": 24, "edad": 4.0},
          f"extrae frecuencia, movilidad, causa, duracion y edad: {h}")
comprobar("causa" not in triaje_chat.extraer_hechos("tiene caida de pelo"), "'caida de pelo' no cuenta como golpe")
comprobar(triaje_chat.extraer_hechos("lleva 2 meses con tos").get("edad") is None, "'lleva 2 meses' es duracion, no edad")

r = conversar("t-golpe", "mi perro se golpeo y no puede caminar")[-1]
comprobar(r["intent"] == "symptoms" and r["ml_triaje"]["nivel_triaje"] == "EMERGENCIA_CRITICA",
          "golpe + no puede caminar -> emergencia (antes ni pasaba por el triaje)")

r1, r2 = conversar("t-preg", "mi perro vomita",
                   "vomita sin parar todo el dia, no tiene fuerzas, no se golpeo, 5 años, desde ayer")
comprobar(r1["provider"] == "triaje-preguntas" and "una sola vez" in r1["response"],
          "ante un vomito sin detalles pregunta si fue una vez o es persistente")
comprobar(ORDEN[r2["ml_triaje"]["nivel_triaje"]] <= 2 and r2["ml_triaje"]["motivos_relato"],
          "vomito persistente sin fuerzas -> al menos Urgencia alta, con motivos")

r = conversar("t-unavez", "mi perro vomito una vez", "camina bien, no se golpeo, tiene 4 años, desde esta mañana")[-1]
comprobar(ORDEN[r["ml_triaje"]["nivel_triaje"]] >= 3, "un solo vomito con buen estado general no se marca urgente")

r = conversar("t-conejo", "mi conejo no come")[-1]
comprobar(r["ml_triaje"]["especie_modelo"] == "Conejo" and ORDEN[r["ml_triaje"]["nivel_triaje"]] <= 2,
          "conejo que no come: el modelo recibe la especie y queda urgente")

# Gemini simulado que intenta restarle importancia a una emergencia
original = app.generate_with_gemini
prompts = []
def gemini_falso(message, intent, history, session_id, triaje=None):
    prompts.append(app.build_user_prompt(message, intent, history, session_id, triaje))
    return "Tranquilo, parece algo leve y puede esperar a manana."
app.generate_with_gemini = gemini_falso
try:
    r = conversar("t-gemini", "a mi perro lo atropellaron")[-1]
finally:
    app.generate_with_gemini = original
comprobar("EVALUACION DE TRIAJE DEL SISTEMA" in prompts[-1] and "Emergencia Veterinaria Inmediata" in prompts[-1],
          "el prompt de Gemini incluye el nivel de triaje decidido")
comprobar(r["response"].startswith(f"{app.PAWS} Evaluacion de triaje: Emergencia")
          and app.AVISO_NIVEL["EMERGENCIA_CRITICA"] in r["response"],
          "aunque Gemini responda, el nivel y el aviso de emergencia se muestran siempre")
comprobar(r["provider"] == "scikit-learn-ml+gemini", "provider indica modelo + redaccion de Gemini")

print("\n--- RECOMENDADOR ---")
productos = [
    {"id": 1, "nombre": "Croquetas Pro Plan Cachorro", "categoria": "Alimento", "descripcion": "alimento para perro cachorro", "stock": 20},
    {"id": 2, "nombre": "Pipeta antipulgas canina", "categoria": "Antiparasitario", "descripcion": "pulgas y garrapatas perro", "stock": 10},
    {"id": 3, "nombre": "Arena sanitaria", "categoria": "Higiene", "descripcion": "arena aglomerante para gato", "stock": 15},
    {"id": 4, "nombre": "Shampoo neutro", "categoria": "Higiene", "descripcion": "shampoo para perro", "stock": 8},
    {"id": 5, "nombre": "Pelota de goma", "categoria": "Accesorios", "descripcion": "juguete para perro", "stock": 0},
    {"id": 6, "nombre": "Alimento gato adulto", "categoria": "Alimento", "descripcion": "croquetas felino adulto", "stock": 12,
     "promo": {"tipo": "PORCENTAJE", "texto": "-10%"}},
]
ventas = [
    {"cliente_id": 10, "productos": [1, 2]},
    {"cliente_id": 11, "productos": [1, 2, 4]},
    {"cliente_id": 12, "productos": [1, 4]},
    {"cliente_id": 13, "productos": [3, 6]},
    {"cliente_id": 14, "productos": [3, 6]},
    {"cliente_id": 15, "productos": [1, 2]},
    {"cliente_id": 99, "productos": [1]},
]
r = recomendador.recomendar({"productos": productos, "ventas": ventas, "especie": "Perro",
                             "etapa": "Cachorro", "necesidad": "Alimento"})
ids = [it["id"] for it in r["items"]]
print("         ranking perro/cachorro/alimento:", [(it["id"], it["afinidad"]) for it in r["items"]])
comprobar(ids[0] == 1, "el alimento para cachorro queda primero")
comprobar(5 not in ids, "no recomienda productos sin stock")
comprobar(ids.index(3) > ids.index(4), "la arena para gato queda por debajo de productos para perro")

r = recomendador.recomendar({"productos": productos, "ventas": ventas, "cliente_id": 99})
top = r["items"][0]
print("         cliente 99 (compro croquetas):", [(it["id"], it["afinidad"]) for it in r["items"]])
comprobar(top["id"] == 2 and any("lift" in f for f in top["factores"]),
          "por historial recomienda la pipeta (se compra junto a las croquetas) y explica la regla")
comprobar(r["metricas"]["clientes_evaluados"] >= 5, "la evaluacion offline se calcula con 5+ clientes")
print("         metricas:", r["metricas"])

print()
if fallos:
    print(f"{len(fallos)} PRUEBA(S) FALLARON")
    sys.exit(1)
print("TODAS LAS PRUEBAS PASARON.")
