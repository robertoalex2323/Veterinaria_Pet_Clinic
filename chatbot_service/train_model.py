"""
Script de entrenamiento para el Modelo Predictivo de Triaje y Diagnostico Veterinario
Veterinaria Pet Clinic - Piura, Peru.

Entrena con Scikit-learn dos clasificadores que comparten las mismas variables de entrada:

  1. Triaje (4 niveles de prioridad).
  2. Diagnostico diferencial por sistema afectado (gastrointestinal, neurologico, ...),
     del que se devuelven los 3 grupos mas probables.

Variables de entrada (ver ml_features.py):
  - Texto de sintomas (TF-IDF de 1 y 2 palabras).
  - Especie (Perro, Gato, Ave, Conejo, Exotico), edad y peso.
  - Signos vitales numericos (temperatura, frecuencia cardiaca y respiratoria) expresados como
    desviacion respecto al rango normal de cada especie.

Ademas guarda una base de casos para sugerir el diagnostico especifico mas parecido
(similitud coseno sobre TF-IDF) dentro de los grupos diferenciales mas probables.

IMPORTANTE sobre los datos: los casos clinicos estan redactados a mano y los signos vitales
de entrenamiento se generan de forma sintetica (semilla fija) a partir del nivel de triaje y
del rango normal de cada especie. Las metricas miden la coherencia del modelo con ese dataset;
no sustituyen una validacion con historias clinicas reales.

DATOS REALES: si existe casos_reales.csv (lo genera exportar_casos_reales.py a partir de las
consultas finalizadas en PostgreSQL), esos casos se suman al entrenamiento con sus signos vitales
medidos (sin aumento sintetico) y una parte se reserva para medir la exactitud sobre casos reales,
que es la metrica que de verdad importa. Ver reentrenar.ps1 para el flujo completo.

Genera modelo_triaje_clinico.pkl y metricas_modelo.json.
Uso:  py -3 train_model.py [--sin-datos-reales] [--casos-reales ruta.csv]
"""

import argparse
import csv
import json
import os
import random
from collections import Counter
from datetime import datetime, timezone

import joblib
import numpy as np
from sklearn.ensemble import RandomForestClassifier
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix
from sklearn.model_selection import train_test_split
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.preprocessing import FunctionTransformer, StandardScaler

from ml_features import (
    ESPECIES,
    RANGOS_NORMALES,
    construir_registro,
    extraer_numericos,
    extraer_texto,
    normalizar_especie,
)

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
MODEL_PATH = os.path.join(BASE_DIR, "modelo_triaje_clinico.pkl")
METRICS_PATH = os.path.join(BASE_DIR, "metricas_modelo.json")
CASOS_REALES_PATH = os.path.join(BASE_DIR, "casos_reales.csv")

SEMILLA = 42
AUMENTOS_POR_CASO = 6
# Cada caso real se repite este numero de veces en el entrenamiento: los redactados a mano se
# multiplican por AUMENTOS_POR_CASO, y sin esta repeticion los reales pesarian poco.
REPETICIONES_CASO_REAL = 3
# Por debajo de este numero de casos reales no se reserva evaluacion (todos van a entrenamiento).
MIN_CASOS_REALES_EVALUACION = 20
NIVELES_VALIDOS = ("EMERGENCIA_CRITICA", "URGENCIA_ALTA", "PRIORIDAD_MEDIA", "CONSULTA_GENERAL")

# Dataset de entrenamiento clinico veterinario para triaje en Piura
# Incluye variedad de sintomas en espanol, coloquiales y tecnicos, con sus categorias y patologias
CASOS_CLINICOS = [
    # --- EMERGENCIA_CRITICA (Nivel 1 - Rojo) ---
    ("Perro", 3.0, 39.8, "perro convulsiona repetidamente, tiene espuma en la boca y no responde a estimulos", "EMERGENCIA_CRITICA", "Sindrome Convulsivo / Estado Epileptico"),
    ("Gato", 2.0, 35.8, "gato atropellado en la avenida, sangrado abundante por hocico y no puede respirar", "EMERGENCIA_CRITICA", "Politraumatismo con Shock Hipovolemico"),
    ("Perro", 5.0, 38.5, "perro ingirio veneno para ratas hace media hora, vomita espuma y saliva constantemente", "EMERGENCIA_CRITICA", "Intoxicacion Aguda por Rodenticida"),
    ("Perro", 8.0, 37.0, "abdomen muy hinchado duro como tambor, intenta vomitar y no puede, no se puede parar", "EMERGENCIA_CRITICA", "Sindrome de Dilatacion-Torsion Volvulo Gastrico (GDV)"),
    ("Gato", 4.0, 39.0, "gato macho puja en la caja de arena gritando de dolor, no sale nada de orina, pene morado", "EMERGENCIA_CRITICA", "Obstruccion Uretral Felina / FLUTD Severo"),
    ("Perro", 1.0, 41.2, "cachorro con shock termico por calor en Piura, jadear desesperado lengua morada y colapso", "EMERGENCIA_CRITICA", "Golpe de Calor Hipertermico Severo"),
    ("Perro", 7.0, 36.5, "perro desmayado colapso repentino, encias completamente blancas palidas y respiracion muy debil", "EMERGENCIA_CRITICA", "Shock Hemorragico o Insuficiencia Cardiorrespiratoria"),
    ("Gato", 1.0, 38.2, "gatito convulsiona despues de ponerle una pipeta para perro, temblores musculares intensos", "EMERGENCIA_CRITICA", "Intoxicacion por Permetrinas"),
    ("Perro", 4.0, 37.5, "perro mordido por otro perro grande en el cuello, herida profunda sangrando a borbotones", "EMERGENCIA_CRITICA", "Hemorragia Arterial / Herida Punzopenetrante Cervical"),
    ("Perro", 6.0, 38.0, "se atraganto con un hueso de pollo, se asfixia, lengua azulada cianotica, intenta toser desesperado", "EMERGENCIA_CRITICA", "Obstruccion de Vias Aereas Superiores"),
    ("Perro", 2.0, 39.6, "convulsiones cada 15 minutos, rigidez de extremidades y desorientacion total", "EMERGENCIA_CRITICA", "Estatus Epileptico / Encefalopatia"),
    ("Gato", 5.0, 35.5, "gato completamente hipotermico no reacciona, cianosis en mucosas y pulso casi imperceptible", "EMERGENCIA_CRITICA", "Colapso Circulatorio Inminente"),

    # --- URGENCIA_ALTA (Nivel 2 - Naranja) ---
    ("Perro", 0.4, 39.9, "cachorro de 4 meses vomita liquido amarillo y tiene diarrea sanguinolenta fetida con olor a pescado podrido", "URGENCIA_ALTA", "Sospecha de Parvovirosis Canina"),
    ("Perro", 0.6, 40.2, "perrito sin vacunas con fiebre muy alta, flema verde en ojos y nariz, tos y decaimiento extremo", "URGENCIA_ALTA", "Sospecha de Distemper (Moquillo Canino)"),
    ("Perro", 3.0, 38.8, "perro cojea de la pata trasera izquierda tras caer de la azotea, mucho dolor al tocar y quejido fuerte", "URGENCIA_ALTA", "Sospecha de Fractura Osea o Luxacion Coxofemoral"),
    ("Gato", 3.0, 39.5, "gato mordido por otro gato, tiene absceso hinchado caliente en la mejilla que supura pus con sangre", "URGENCIA_ALTA", "Absceso Infeccioso Facial Severo"),
    ("Perro", 5.0, 39.4, "vomitos continuos mas de 6 veces en el dia, diarrea liquida no retiene agua y deshidratacion moderada", "URGENCIA_ALTA", "Gastroenteritis Severa con Deshidratacion"),
    ("Perro", 2.0, 39.7, "orina con sangre abundante color rojo oscuro, dolor abdominal marcado y fiebre", "URGENCIA_ALTA", "Infeccion Urinaria Aguda / Hematuria"),
    ("Gato", 0.5, 40.0, "gatito bebe con diarrea amarilla profusa, hipotermia inicial y rechazo absoluto del biberon", "URGENCIA_ALTA", "Panleucopenia Felina / Enteritis Viral"),
    ("Perro", 4.0, 38.6, "ojo muy rojo cerrado con secrecion mucosa abundante y lesion blanquecina en cornea", "URGENCIA_ALTA", "Ulcera Corneal Aguda"),
    ("Perro", 1.5, 39.8, "fiebre alta de 40 grados, petequias puntitos rojos en abdomen y garrapatas adheridas en Piura", "URGENCIA_ALTA", "Ehrlichiosis Canina Aguda"),
    ("Perro", 6.0, 39.2, "herida abierta en el lomo llena de gusanos gusanera activa miasis y muy mal olor", "URGENCIA_ALTA", "Miasis Cutanea Severa con Infeccion"),
    ("Gato", 2.0, 39.3, "gato vomita bilis repetidamente, dolor agudo en abdomen y letargo pronunciado", "URGENCIA_ALTA", "Sospecha de Cuerpo Extrano Intestinal"),
    ("Perro", 0.8, 40.1, "diarrea liquida con estrias de sangre fresca, inapetencia y deshidratacion marcada", "URGENCIA_ALTA", "Gastroenteritis Infecciosa"),

    # --- PRIORIDAD_MEDIA (Nivel 3 - Amarillo) ---
    ("Perro", 4.0, 38.7, "perro con tos seca carrasposa como si tuviera algo atorado en la garganta tras visitar parque", "PRIORIDAD_MEDIA", "Traqueobronquitis Infecciosa (Tos de las Perreras)"),
    ("Gato", 3.0, 38.9, "gato estornuda con frecuencia, legañas transparentes en ojos y secrecion nasal leve", "PRIORIDAD_MEDIA", "Rinotraqueitis Felina Leve / Complejo Respiratorio"),
    ("Perro", 2.0, 38.5, "vomito una sola vez ayer comida sin digerir, esta un poco desganado pero toma agua normalmente", "PRIORIDAD_MEDIA", "Indigestion Dietetica Leve"),
    ("Perro", 7.0, 38.4, "cojera leve en pata delantera al levantarse por la mañana, luego de caminar un rato mejora", "PRIORIDAD_MEDIA", "Osteoartrosis Degenerativa Cronica"),
    ("Perro", 1.0, 38.9, "diarrea pastosa con mucosidad desde ayer, sin sangre, animo estable y bebe agua", "PRIORIDAD_MEDIA", "Parasitosis Intestinal / Giardiasis"),
    ("Gato", 5.0, 38.6, "se limpia excesivamente el lomo, tiene zonas sin pelo alopécicas y pequenas costras", "PRIORIDAD_MEDIA", "Dermatitis Acarina o Alergia Leve"),
    ("Perro", 3.0, 38.8, "sacude mucho la cabeza hacia un lado, oreja caliente con cera marron oscura y olor vinagre", "PRIORIDAD_MEDIA", "Otitis Externa Bacteriana o por Levaduras"),
    ("Gato", 4.0, 38.7, "conjuntivitis en ambos ojos, parpadea con frecuencia pero come bien", "PRIORIDAD_MEDIA", "Conjuntivitis Felina Infecciosa"),
    ("Perro", 5.0, 38.6, "inapetencia moderada desde hace dos dias, come la mitad de su porcion y duerme mas tiempo", "PRIORIDAD_MEDIA", "Sindrome Febril o Malestar General"),
    ("Perro", 8.0, 38.3, "bulto o nodulo blando debajo de la piel en el costado del pecho, no duele al tacto", "PRIORIDAD_MEDIA", "Sospecha de Lipoma o Neoplasia Benigna"),
    ("Gato", 6.0, 38.8, "tose ocasionalmente con cuello extendido como queriendo botar bolas de pelo", "PRIORIDAD_MEDIA", "Tricobezoares (Bolas de Pelo) / Asma Felino Leve"),
    ("Perro", 2.5, 38.9, "se lame constantemente la pata entre los dedos, piel enrojecida e inflamada", "PRIORIDAD_MEDIA", "Pododermatitis Interdigital"),

    # --- CONSULTA_GENERAL (Nivel 4 - Verde) ---
    ("Perro", 2.0, 38.4, "el perro tiene muchas pulgas y garrapatas en las orejas y lomo, se rasca ocasionalmente", "CONSULTA_GENERAL", "Ectoparasitosis (Pulgas y Garrapatas)"),
    ("Gato", 1.0, 38.5, "consulta de rutina para aplicacion de vacuna antirrabica y desparasitacion trimestral", "CONSULTA_GENERAL", "Control Preventivo y Plan de Vacunacion"),
    ("Perro", 0.3, 38.6, "primera consulta de cachorro sano, revision general, carnet de vacunacion y corte de uñas", "CONSULTA_GENERAL", "Evaluacion Pediatrica Preventiva"),
    ("Perro", 5.0, 38.3, "mal aliento sarro amarillento en los dientes y encias un poco rojas, come croquetas bien", "CONSULTA_GENERAL", "Enfermedad Periodontal Grado 1-2"),
    ("Gato", 2.0, 38.4, "evaluacion prequirurgica para esterilizacion o castracion de mascota sana", "CONSULTA_GENERAL", "Evaluacion Prequirurgica Electiva"),
    ("Perro", 4.0, 38.5, "caida de pelo estacional abundante por muda de pelaje, piel sana sin lesiones ni picazon", "CONSULTA_GENERAL", "Muda Estacional Fisiologica"),
    ("Perro", 3.0, 38.4, "necesito baño medicado y corte higienico en la peluqueria canina", "CONSULTA_GENERAL", "Servicio de Grooming / Estetica Canina"),
    ("Gato", 3.0, 38.5, "desparasitacion preventiva interna, botó una pequeña lombriz en heces duras", "CONSULTA_GENERAL", "Plan Antiparasitario Preventivo"),
    ("Perro", 6.0, 38.3, "control de peso y cambio de dieta a alimento senior bajo en calorias", "CONSULTA_GENERAL", "Asesoria Nutricional Clinica"),
    ("Perro", 1.5, 38.5, "desea certificado de salud de viaje para transporte aereo nacional", "CONSULTA_GENERAL", "Certificacion Medico-Veterinaria de Viaje"),
    ("Gato", 2.5, 38.4, "chequeo general anual de gato casero completamente asintomatico", "CONSULTA_GENERAL", "Chequeo Preventivo Anual"),
    ("Perro", 2.0, 38.5, "manchas oscuras en la panza sin picor, piel sana parece pigmentacion natural", "CONSULTA_GENERAL", "Hiperpigmentacion Fisiologica Cutanea"),
]

# Ampliacion sintetica de casos variando terminologia para enriquecer el vocabulario
VARIACIONES = [
    # Emergencias
    ("convulsiona sin parar, rigidez y espuma", "EMERGENCIA_CRITICA", "Sindrome Convulsivo Agudo"),
    ("atropellado por moto, no mueve las patas traseras y sangra", "EMERGENCIA_CRITICA", "Traumatismo Medular / Shock"),
    ("comio veneno o raticida, pupilas dilatadas y colapso", "EMERGENCIA_CRITICA", "Intoxicacion Aguda"),
    ("ahogo asfixia con objeto extrano, encias moradas", "EMERGENCIA_CRITICA", "Obstruccion Respiratoria Aguda"),
    ("estomago inflado y duro, intenta regurgitar y quejido constante", "EMERGENCIA_CRITICA", "Torsion Gastrica Inminente"),
    ("desmayado inconsciente en el piso, golpe de calor en Piura", "EMERGENCIA_CRITICA", "Golpe de Calor Severo"),

    # Urgencias
    ("parvovirus confirmado por sintomas, vomito con sangre y olor fetido", "URGENCIA_ALTA", "Parvovirus Canino Agudo"),
    ("distemper moquillo sospecha, secrecion purulenta y fiebre 40", "URGENCIA_ALTA", "Distemper Canino"),
    ("patita rota con deformidad tras caida, llanto de dolor", "URGENCIA_ALTA", "Fractura Osea Traumatica"),
    ("fiebre 40.5 erlichia garrapatas apatia total no come", "URGENCIA_ALTA", "Ehrlichiosis Canina Aguda"),
    ("vomitos frecuentes mas de 5 veces y deshidratado", "URGENCIA_ALTA", "Gastroenteritis Severa"),
    ("ojo con herida o corte, parpado cerrado e hinchado", "URGENCIA_ALTA", "Trauma Ocular / Ulcera"),

    # Prioridad media
    ("tos seca tipo bocina de ganso tos de las perreras", "PRIORIDAD_MEDIA", "Traqueobronquitis Infecciosa"),
    ("rascado continuo de oreja con pus o cerumen oscuro", "PRIORIDAD_MEDIA", "Otitis Externa"),
    ("diarrea blanda sin sangre dos dias, come poco", "PRIORIDAD_MEDIA", "Enteritis Leve"),
    ("cojea levemente al caminar pero apoya la pata", "PRIORIDAD_MEDIA", "Claudicacion Leve"),
    ("estornudos frecuentes y lagrimeo en gatito", "PRIORIDAD_MEDIA", "Complejo Respiratorio Felino"),
    ("perdida de apetito decaido desde ayer", "PRIORIDAD_MEDIA", "Malestar General Inespecifico"),

    # Consulta general
    ("vacunacion sextuple y rabia al dia", "CONSULTA_GENERAL", "Plan de Vacunacion Preventivo"),
    ("pulgas y garrapatas revision de pelaje", "CONSULTA_GENERAL", "Ectoparasitosis Canina"),
    ("corte de uñas y limpieza dental profilaxis", "CONSULTA_GENERAL", "Profilaxis y Cuidado General"),
    ("chequeo rutinario mascota sana", "CONSULTA_GENERAL", "Consulta Preventiva General"),
    ("desparasitacion en pastillas preventiva", "CONSULTA_GENERAL", "Desparasitacion Interna"),
    ("bano antipulgas y peluqueria", "CONSULTA_GENERAL", "Higiene y Estetica"),
]


# Casos de especies no tradicionales (Ave, Conejo, Exotico).
# (especie, edad en anios o None, temperatura o None, sintomas, nivel de triaje, diagnostico)
CASOS_OTRAS_ESPECIES = [
    # --- Aves ---
    ("Ave", 4.0, None, "loro esponjado en el fondo de la jaula, respira con la boca abierta y mueve la cola con cada respiracion", "EMERGENCIA_CRITICA", "Dificultad Respiratoria Severa / Aerosaculitis"),
    ("Ave", 1.0, None, "periquito cayo de la percha despues de que se quemo una sarten de teflon en la cocina, jadea", "EMERGENCIA_CRITICA", "Intoxicacion por Inhalacion de PTFE (Teflon)"),
    ("Ave", 2.0, None, "se rompio una pluma nueva del ala y sangra sin parar, el piso de la jaula lleno de sangre", "EMERGENCIA_CRITICA", "Hemorragia por Pluma en Crecimiento"),
    ("Ave", 3.0, None, "cacatua hembra puja con la cola, abdomen hinchado, no logra poner el huevo desde ayer y esta decaida", "URGENCIA_ALTA", "Retencion de Huevo / Distocia Aviar"),
    ("Ave", 5.0, None, "heces verdes liquidas, ojos llorosos, secrecion nasal y plumas erizadas, no come semillas", "URGENCIA_ALTA", "Sospecha de Clamidiosis Aviar (Psitacosis)"),
    ("Ave", 2.0, None, "regurgita semillas varias veces al dia, buche inflado con olor agrio", "URGENCIA_ALTA", "Ingluvitis / Estasis de Buche"),
    ("Ave", 6.0, None, "se arranca las plumas del pecho y de las alas, zonas peladas pero come normal", "PRIORIDAD_MEDIA", "Picaje / Trastorno de Plumaje"),
    ("Ave", 3.0, None, "costras blancas esponjosas en la cera del pico y en las patas, pico deformado", "PRIORIDAD_MEDIA", "Sarna Cnemidocoptica"),
    ("Ave", 8.0, None, "pico sobrecrecido y uñas muy largas, le cuesta comer semillas grandes", "PRIORIDAD_MEDIA", "Sobrecrecimiento de Pico (Odontologia Aviar)"),
    ("Ave", 1.0, None, "ave nueva comprada en el mercado, control general, sexado y corte de uñas", "CONSULTA_GENERAL", "Chequeo Preventivo Aviar"),
    ("Ave", 4.0, None, "solo come semillas de girasol, quiero cambiar su dieta a pellets y frutas", "CONSULTA_GENERAL", "Asesoria Nutricional Aviar"),

    # --- Conejos ---
    ("Conejo", 3.0, 37.4, "conejo no come ni hace bolitas desde hace 12 horas, abdomen duro, rechina los dientes y no se mueve", "EMERGENCIA_CRITICA", "Estasis Gastrointestinal / Ileo del Conejo"),
    ("Conejo", 2.0, 41.2, "conejo tumbado de lado jadeando con las orejas muy calientes en pleno sol de Piura", "EMERGENCIA_CRITICA", "Golpe de Calor en Conejo"),
    ("Conejo", 4.0, 38.8, "conejo cayo de los brazos, arrastra las patas traseras y no las puede mover", "EMERGENCIA_CRITICA", "Traumatismo Medular / Fractura Vertebral"),
    ("Conejo", 5.0, 39.0, "cabeza ladeada de golpe, gira en circulos y rueda sin control, ojos se mueven de lado a lado", "URGENCIA_ALTA", "Sindrome Vestibular (Encephalitozoon cuniculi)"),
    ("Conejo", 0.2, 39.9, "gazapo con diarrea liquida muy fetida, panza hinchada y decaimiento", "URGENCIA_ALTA", "Enteritis del Gazapo / Enterotoxemia"),
    ("Conejo", 6.0, 39.5, "gusanos alrededor de la cola y zona genital sucia de heces, olor muy fuerte", "URGENCIA_ALTA", "Miasis Perianal en Conejo"),
    ("Conejo", 5.0, 39.2, "bulto duro en la mandibula que crece, babea y come menos", "URGENCIA_ALTA", "Absceso Dental Mandibular"),
    ("Conejo", 3.0, 39.0, "babea, menton mojado, deja caer la comida, dientes delanteros largos y torcidos", "PRIORIDAD_MEDIA", "Maloclusion Dental del Conejo"),
    ("Conejo", 2.0, 39.6, "estornudos frecuentes con moco blanco espeso, se limpia la nariz con las patas", "PRIORIDAD_MEDIA", "Rinitis / Pasteurelosis Respiratoria"),
    ("Conejo", 1.5, 39.1, "caspa que camina en el lomo y pierde pelo en parches, se rasca poco", "PRIORIDAD_MEDIA", "Dermatitis por Cheyletiella"),
    ("Conejo", 0.5, 39.0, "quiero vacunarlo contra mixomatosis y enfermedad hemorragica del conejo", "CONSULTA_GENERAL", "Plan de Vacunacion del Conejo"),
    ("Conejo", 1.0, 39.0, "control general de coneja sana para esterilizacion y revision de dientes", "CONSULTA_GENERAL", "Evaluacion Prequirurgica de Conejo"),

    # --- Exoticos (roedores pequenos, hurones, reptiles) ---
    ("Exotico", 0.3, None, "hamster con la cola mojada, diarrea profusa, encorvado y muy letargico", "EMERGENCIA_CRITICA", "Enteritis Proliferativa (Cola Mojada) en Hamster"),
    ("Exotico", 2.0, None, "iguana con temblores y convulsiones, patas blandas que no la sostienen, mandibula blanda", "EMERGENCIA_CRITICA", "Hipocalcemia / Enfermedad Metabolica Osea del Reptil"),
    ("Exotico", 3.0, None, "huron vomita y no hace heces, se comio un pedazo de goma de una sandalia", "URGENCIA_ALTA", "Cuerpo Extrano Gastrointestinal en Huron"),
    ("Exotico", 10.0, None, "tortuga con un prolapso rojo que sale por la cloaca y no se retrae", "URGENCIA_ALTA", "Prolapso Cloacal en Reptil"),
    ("Exotico", 4.0, None, "cuy cobayo con encias que sangran, cojea, no come y tiene las articulaciones hinchadas", "URGENCIA_ALTA", "Escorbuto (Deficit de Vitamina C) en Cobayo"),
    ("Exotico", 1.0, None, "cobayo se rasca muchisimo, grita al tocarlo, costras y perdida de pelo en el lomo", "PRIORIDAD_MEDIA", "Sarna por Trixacarus caviae"),
    ("Exotico", 6.0, None, "tortuga de agua con los ojos hinchados y cerrados, no quiere comer", "PRIORIDAD_MEDIA", "Hipovitaminosis A en Tortuga"),
    ("Exotico", 2.0, None, "cobayo babea y adelgaza, deja caer el heno, dientes muy largos", "PRIORIDAD_MEDIA", "Maloclusion Dental en Roedor"),
    ("Exotico", 0.5, None, "hamster recien adoptado, revision general y consejos de jaula y alimentacion", "CONSULTA_GENERAL", "Chequeo Preventivo de Exotico"),
    ("Exotico", 3.0, None, "serpiente en muda, quiero revisar la temperatura y humedad del terrario", "CONSULTA_GENERAL", "Asesoria de Manejo de Terrario"),
]

# Reformulaciones de los cuadros clave de las especies nuevas, para que el modelo no dependa
# de una unica forma de describirlos. (especie, sintomas, nivel, diagnostico)
VARIACIONES_OTRAS_ESPECIES = [
    ("Conejo", "conejo sin comer desde ayer, no hace cacas, barriga dura y rechina los dientes", "EMERGENCIA_CRITICA", "Estasis Gastrointestinal / Ileo del Conejo"),
    ("Conejo", "no come heno ni bolitas, esta quieto encorvado y con dolor de panza", "EMERGENCIA_CRITICA", "Estasis Gastrointestinal / Ileo del Conejo"),
    ("Conejo", "conejo jadea con la boca abierta por el calor, orejas rojas y calientes", "EMERGENCIA_CRITICA", "Golpe de Calor en Conejo"),
    ("Conejo", "cabeza torcida hacia un lado, pierde el equilibrio y se cae", "URGENCIA_ALTA", "Sindrome Vestibular (Encephalitozoon cuniculi)"),
    ("Conejo", "dientes largos, babea y no puede masticar bien", "PRIORIDAD_MEDIA", "Maloclusion Dental del Conejo"),
    ("Conejo", "vacunas del conejo y control anual", "CONSULTA_GENERAL", "Plan de Vacunacion del Conejo"),
    ("Ave", "periquito respira con dificultad, abre el pico y balancea la cola, esta inflado", "EMERGENCIA_CRITICA", "Dificultad Respiratoria Severa / Aerosaculitis"),
    ("Ave", "canario en el piso de la jaula sin fuerza tras humo de sarten antiadherente", "EMERGENCIA_CRITICA", "Intoxicacion por Inhalacion de PTFE (Teflon)"),
    ("Ave", "ave hembra no puede poner el huevo, hace fuerza y esta decaida", "URGENCIA_ALTA", "Retencion de Huevo / Distocia Aviar"),
    ("Ave", "se pica las plumas y tiene calvas en el pecho", "PRIORIDAD_MEDIA", "Picaje / Trastorno de Plumaje"),
    ("Ave", "revision de periquito nuevo y corte de pico y uñas", "CONSULTA_GENERAL", "Chequeo Preventivo Aviar"),
    ("Exotico", "hamster con diarrea, zona de la cola humeda y muy decaido", "EMERGENCIA_CRITICA", "Enteritis Proliferativa (Cola Mojada) en Hamster"),
    ("Exotico", "reptil con temblores, no se sostiene y tiene la mandibula blanda", "EMERGENCIA_CRITICA", "Hipocalcemia / Enfermedad Metabolica Osea del Reptil"),
    ("Exotico", "cuy no come, le sangran las encias y le duelen las patas", "URGENCIA_ALTA", "Escorbuto (Deficit de Vitamina C) en Cobayo"),
    ("Exotico", "cuy con picazon fuerte, costras y calvas", "PRIORIDAD_MEDIA", "Sarna por Trixacarus caviae"),
    ("Exotico", "revision general de huron sano y consejos de alimentacion", "CONSULTA_GENERAL", "Chequeo Preventivo de Exotico"),
]

# Asignacion de cada diagnostico a un grupo diferencial (sistema afectado).
# El orden importa: gana la primera coincidencia.
GRUPOS_DIFERENCIALES = [
    ("Neurologico", ("convuls", "epilep", "encefalo", "vestibular", "medular")),
    ("Toxicologico", ("intoxic", "rodentic", "permetrin", "ptfe")),
    ("Reproductivo", ("huevo", "distocia", "prolapso")),
    ("Metabolico y ambiental", ("golpe de calor", "hipertermic", "metabolica osea", "hipocalcem", "escorbuto", "hipovitaminosis")),
    ("Infeccioso sistemico", ("parvo", "distemper", "moquillo", "panleuco", "ehrlich", "clamid", "psitacosis", "febril", "malestar general")),
    ("Cardiorrespiratorio", ("respirat", "vias aereas", "colapso circulatorio", "cardiorrespiratoria", "aerosac",
                             "traqueobronq", "rinotraque", "asma", "pasteurel", "rinitis")),
    ("Trauma y hemorragia", ("politraumat", "hemorrag", "herida", "traumatismo", "shock", "pluma en crecimiento")),
    ("Musculoesqueletico", ("fractura", "luxacion", "osteoart", "claudic")),
    ("Urinario", ("urinar", "uretral", "flutd", "hematuria")),
    ("Odontologico", ("periodont", "dental", "maloclus", "pico")),
    ("Oftalmologico y otico", ("cornea", "conjuntiv", "ocular", "otitis")),
    ("Dermatologico y parasitos externos", ("dermat", "acar", "sarna", "ectopara", "miasis", "absceso", "picaje",
                                            "muda", "hiperpigment", "trixacar")),
    ("Gastrointestinal", ("gastr", "enterit", "indigest", "cuerpo extrano", "estasis", "ileo", "torsion", "dilatacion",
                          "tricobez", "parasitosis intestinal", "ingluvitis")),
    ("Oncologico", ("lipoma", "neoplas")),
    ("Preventivo y bienestar", ("control", "vacun", "chequeo", "evaluacion", "certific", "grooming", "estetica",
                                "higiene", "antiparasit", "desparasit", "nutricion", "profilaxis", "preventiv",
                                "asesoria")),
]

PESO_TIPICO_KG = {"Perro": (3.0, 35.0), "Gato": (2.5, 6.5), "Ave": (0.03, 0.9), "Conejo": (1.0, 4.5), "Exotico": (0.05, 3.0)}


def grupo_diferencial(diagnostico, estricto=True):
    texto = diagnostico.lower()
    for grupo, claves in GRUPOS_DIFERENCIALES:
        if any(c in texto for c in claves):
            return grupo
    if not estricto:
        return None
    raise ValueError(f"Diagnostico sin grupo diferencial asignado: {diagnostico!r}")


def cargar_casos_reales(ruta):
    """
    Lee casos_reales.csv. Cada caso: {"registro", "nivel", "diagnostico", "grupo"}.
    "grupo" es None si el diagnostico escrito por el veterinario no encaja en GRUPOS_DIFERENCIALES:
    ese caso se usa para el triaje pero no para el diferencial.
    """
    if not ruta or not os.path.exists(ruta):
        return []
    casos = []
    with open(ruta, encoding="utf-8", newline="") as f:
        for fila in csv.DictReader(f):
            nivel = (fila.get("nivel") or "").strip()
            sintomas = (fila.get("sintomas") or "").strip()
            if nivel not in NIVELES_VALIDOS or len(sintomas) < 5:
                continue
            diagnostico = (fila.get("diagnostico") or "").strip()
            casos.append({
                "registro": construir_registro(
                    fila.get("especie"), fila.get("edad"), fila.get("peso"), fila.get("temperatura"),
                    fila.get("frecuencia_cardiaca"), fila.get("frecuencia_respiratoria"), sintomas),
                "nivel": nivel,
                "diagnostico": diagnostico,
                "grupo": grupo_diferencial(diagnostico, estricto=False) if diagnostico else None,
            })
    return casos


def dividir_casos_reales(reales):
    """80/20 estratificado por nivel cuando hay suficientes casos; si no, todos a entrenamiento."""
    if len(reales) < MIN_CASOS_REALES_EVALUACION:
        return reales, []
    niveles = [c["nivel"] for c in reales]
    estratos = niveles if min(Counter(niveles).values()) >= 2 else None
    idx_train, idx_test = train_test_split(list(range(len(reales))), test_size=0.20,
                                           random_state=SEMILLA, stratify=estratos)
    return [reales[i] for i in idx_train], [reales[i] for i in idx_test]


def agregar_reales(reales, X_triaje, y_nivel, X_dif, y_grupo, repeticiones):
    for caso in reales:
        for _ in range(repeticiones):
            X_triaje.append(caso["registro"])
            y_nivel.append(caso["nivel"])
            if caso["grupo"]:
                X_dif.append(caso["registro"])
                y_grupo.append(caso["grupo"])


def casos_base():
    """Lista unificada de casos: (especie, edad, temperatura, sintomas, nivel, diagnostico, grupo)."""
    casos = []
    for especie, edad, temp, sintoma, nivel, diag in CASOS_CLINICOS + CASOS_OTRAS_ESPECIES:
        casos.append((especie, edad, temp, sintoma, nivel, diag, grupo_diferencial(diag)))
    for sintoma, nivel, diag in VARIACIONES:
        for especie in ("Perro", "Gato"):
            casos.append((especie, None, None, sintoma, nivel, diag, grupo_diferencial(diag)))
    for especie, sintoma, nivel, diag in VARIACIONES_OTRAS_ESPECIES:
        casos.append((especie, None, None, sintoma, nivel, diag, grupo_diferencial(diag)))
    return casos


# Probabilidad de que un caso de cada nivel se presente con TODOS sus signos vitales normales.
# Se sortea una vez por registro (no por signo): asi existen emergencias con signos normales
# (intoxicacion o estasis tempranas) y el modelo no aprende que "signos normales = leve".
PROB_SIGNOS_NORMALES = {
    "CONSULTA_GENERAL": 1.0,
    "PRIORIDAD_MEDIA": 0.70,
    "URGENCIA_ALTA": 0.45,
    "EMERGENCIA_CRITICA": 0.35,
}


def _valor_normal(rng, bajo, alto):
    return rng.uniform(bajo + 0.15 * (alto - bajo), alto - 0.15 * (alto - bajo))


def _valor_alterado(rng, especie, vital, nivel):
    """Valor fuera de rango con una intensidad acorde al nivel de triaje."""
    bajo, alto = RANGOS_NORMALES[especie][vital]
    if vital == "temperatura":
        if nivel == "PRIORIDAD_MEDIA":
            return rng.uniform(alto + 0.1, alto + 0.8)
        if nivel == "URGENCIA_ALTA":
            return rng.uniform(alto + 0.5, alto + 1.8)
        return rng.uniform(alto + 1.2, alto + 2.8) if rng.random() < 0.6 else rng.uniform(bajo - 3.0, bajo - 0.8)
    if nivel == "PRIORIDAD_MEDIA":
        return alto * rng.uniform(1.02, 1.15)
    if nivel == "URGENCIA_ALTA":
        return alto * rng.uniform(1.1, 1.4)
    return alto * rng.uniform(1.35, 1.9) if rng.random() < 0.7 else bajo * rng.uniform(0.45, 0.8)


def muestrear_signos(rng, especie, nivel):
    """Devuelve {temperatura, frecuencia_cardiaca, frecuencia_respiratoria} coherentes con el nivel."""
    signos = {}
    alterado = rng.random() >= PROB_SIGNOS_NORMALES[nivel]
    # Si el caso viene alterado, al menos un signo lo esta; los demas pueden seguir normales
    obligado = rng.choice(VITALES_ORDEN) if alterado else None
    for vital in VITALES_ORDEN:
        bajo, alto = RANGOS_NORMALES[especie][vital]
        if alterado and (vital == obligado or rng.random() < 0.5):
            valor = _valor_alterado(rng, especie, vital, nivel)
        else:
            valor = _valor_normal(rng, bajo, alto)
        signos[vital] = round(valor, 1) if vital == "temperatura" else float(round(valor))
    return signos


VITALES_ORDEN = ("temperatura", "frecuencia_cardiaca", "frecuencia_respiratoria")


def aumentar_caso(rng, caso, n):
    """
    Genera n registros por caso variando edad, peso y signos vitales.
    Una parte de los campos se deja vacia a proposito para que el modelo funcione cuando el
    veterinario no registra todos los signos (por ejemplo en la consulta rapida).
    """
    especie, edad, temp, sintoma, nivel, _diag, _grupo = caso
    registros = []
    for k in range(n):
        esp = especie if (k == 0 or rng.random() > 0.08) else ""
        esp_rangos = esp or especie

        edad_k = None
        if edad is not None and rng.random() > 0.2:
            edad_k = max(0.05, edad * rng.uniform(0.85, 1.15))

        peso_k = None
        if rng.random() > 0.25:
            lo, hi = PESO_TIPICO_KG[esp_rangos]
            factor = 0.4 if (edad_k is not None and edad_k < 1 and esp_rangos in ("Perro", "Gato")) else 1.0
            peso_k = round(rng.uniform(lo, hi) * factor, 2)

        signos = muestrear_signos(rng, esp_rangos, nivel)
        if temp is not None and rng.random() < 0.7:
            signos["temperatura"] = round(temp + rng.gauss(0, 0.15), 1)   # temperatura del caso redactado
        if rng.random() < 0.15:
            signos["temperatura"] = None
        if rng.random() < 0.3:
            signos["frecuencia_cardiaca"] = signos["frecuencia_respiratoria"] = None

        registros.append(construir_registro(
            esp, edad_k, peso_k, signos["temperatura"], signos["frecuencia_cardiaca"],
            signos["frecuencia_respiratoria"], sintoma))
    return registros


def expandir(casos, indices, rng):
    X, y_nivel, y_grupo = [], [], []
    for i in indices:
        for registro in aumentar_caso(rng, casos[i], AUMENTOS_POR_CASO):
            X.append(registro)
            y_nivel.append(casos[i][4])
            y_grupo.append(casos[i][6])
    return X, y_nivel, y_grupo


def crear_pipeline(tarea):
    """
    tarea="triaje": Regresion Logistica (mejor exactitud y probabilidades mejor calibradas
                    en la comparacion con 8 particiones: ~80% frente a ~76% del Random Forest).
    tarea="diferencial": Random Forest (mejor exactitud top-3 entre grupos diferenciales).
    En ambos casos el texto se representa con n-gramas de caracteres, que toleran faltas de
    ortografia y variantes ("vomita", "vomitos", "vomito").
    """
    variables = FeatureUnion([
        ("texto", Pipeline([
            ("extraer", FunctionTransformer(extraer_texto)),
            ("tfidf", TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5), max_features=6000,
                                      strip_accents="unicode", lowercase=True, sublinear_tf=True)),
        ])),
        ("vitales", Pipeline([
            ("extraer", FunctionTransformer(extraer_numericos)),
            ("escala", StandardScaler()),
        ])),
    ])
    if tarea == "triaje":
        clasificador = LogisticRegression(C=5.0, max_iter=3000, class_weight="balanced")
    else:
        clasificador = RandomForestClassifier(n_estimators=300, class_weight="balanced",
                                              random_state=SEMILLA, n_jobs=-1)
    return Pipeline([("variables", variables), ("clasificador", clasificador)])


def exactitud_top_k(pipeline, X, y, k=3):
    probas = pipeline.predict_proba(X)
    clases = pipeline.classes_
    top = np.argsort(probas, axis=1)[:, ::-1][:, :k]
    aciertos = sum(1 for fila, real in zip(top, y) if real in clases[fila])
    return aciertos / len(y)


def aporte_signos_vitales(pipeline, X, y):
    """
    Prueba de ablacion: exactitud con los signos vitales registrados frente a la misma evaluacion
    borrandolos (como si no se hubieran medido). La diferencia es lo que aportan al triaje.
    """
    sin_vitales = [dict(r, temperatura=None, frecuencia_cardiaca=None, frecuencia_respiratoria=None) for r in X]
    con = accuracy_score(y, pipeline.predict(X))
    sin = accuracy_score(y, pipeline.predict(sin_vitales))
    return {"accuracy_con_vitales": round(con, 4), "accuracy_sin_vitales": round(sin, 4),
            "aporte_puntos": round((con - sin) * 100, 1)}


def entrenar_y_evaluar(ruta_casos_reales=CASOS_REALES_PATH):
    rng = random.Random(SEMILLA)
    casos = casos_base()
    reales = cargar_casos_reales(ruta_casos_reales)
    reales_train, reales_test = dividir_casos_reales(reales)
    niveles = [c[4] for c in casos]

    # El split se hace por CASO original (antes de aumentar) para que las variantes sinteticas
    # de un mismo caso no queden a la vez en entrenamiento y en evaluacion.
    idx_train, idx_test = train_test_split(
        list(range(len(casos))), test_size=0.20, random_state=SEMILLA, stratify=niveles)

    X_train, yn_train, yg_train = expandir(casos, idx_train, rng)
    X_test, yn_test, yg_test = expandir(casos, idx_test, rng)
    # El diferencial usa listas propias: los casos reales sin grupo solo entran al triaje.
    Xd_train, Xd_test = list(X_train), list(X_test)
    agregar_reales(reales_train, X_train, yn_train, Xd_train, yg_train, REPETICIONES_CASO_REAL)
    agregar_reales(reales_test, X_test, yn_test, Xd_test, yg_test, 1)

    print(f"Casos base: {len(casos)} ({len(idx_train)} entrenamiento / {len(idx_test)} evaluacion)")
    print(f"Casos reales ({ruta_casos_reales or 'desactivados'}): {len(reales)} "
          f"({len(reales_train)} entrenamiento / {len(reales_test)} evaluacion)")
    print(f"Registros tras aumento: {len(X_train)} / {len(X_test)}")
    # Composicion del dataset de entrenamiento/evaluacion (lo muestra el panel del administrador)
    casos_redactados = len(casos)
    registros_reales = len(reales_train) * REPETICIONES_CASO_REAL + len(reales_test)
    print("Especies:", dict(Counter(c[0] for c in casos)))

    # ---------------- Triaje ----------------
    triaje = crear_pipeline("triaje")
    triaje.fit(X_train, yn_train)
    pred = triaje.predict(X_test)
    clases = sorted(set(niveles) | {c["nivel"] for c in reales})
    accuracy = accuracy_score(yn_test, pred)
    cm = confusion_matrix(yn_test, pred, labels=clases)
    reporte = classification_report(yn_test, pred, labels=clases, output_dict=True, zero_division=0)

    # Exactitud por especie (para ver que las especies nuevas no quedan relegadas)
    por_especie = {}
    for especie in ESPECIES:
        idx = [i for i, r in enumerate(X_test) if r["especie"] == especie]
        if idx:
            por_especie[especie] = round(accuracy_score([yn_test[i] for i in idx], [pred[i] for i in idx]), 4)

    # ---------------- Diferencial ----------------
    diferencial = crear_pipeline("diferencial")
    diferencial.fit(Xd_train, yg_train)
    dif_top1 = accuracy_score(yg_test, diferencial.predict(Xd_test))
    dif_top3 = exactitud_top_k(diferencial, Xd_test, yg_test, k=3)

    # ---------------- Evaluacion solo con casos reales ----------------
    metricas_reales = {"total": len(reales), "entrenamiento": len(reales_train), "evaluacion": len(reales_test),
                       "por_nivel": dict(Counter(c["nivel"] for c in reales)),
                       "por_especie": dict(Counter(c["registro"]["especie"] or "Desconocida" for c in reales))}
    if reales_test:
        y_real = [c["nivel"] for c in reales_test]
        pred_real = triaje.predict([c["registro"] for c in reales_test])
        metricas_reales["accuracy"] = round(accuracy_score(y_real, pred_real), 4)
        metricas_reales["matriz_confusion"] = confusion_matrix(y_real, pred_real, labels=clases).tolist()

    print("\n==========================================")
    print("RESULTADOS DE EVALUACION (casos no vistos)")
    print("==========================================")
    print(f"Triaje - exactitud: {accuracy * 100:.2f}%")
    print(classification_report(yn_test, pred, labels=clases, zero_division=0))
    print("Matriz de confusion", clases)
    print(cm)
    print("Exactitud por especie:", por_especie)
    print(f"Diferencial - top-1: {dif_top1 * 100:.2f}%  top-3: {dif_top3 * 100:.2f}%")
    if "accuracy" in metricas_reales:
        print(f"Triaje - exactitud SOLO en casos reales no vistos: {metricas_reales['accuracy'] * 100:.2f}% "
              f"({len(reales_test)} casos)")
    elif reales:
        print(f"Casos reales insuficientes para evaluar (minimo {MIN_CASOS_REALES_EVALUACION}): "
              "todos se usan para entrenar.")

    aporte = aporte_signos_vitales(triaje, X_test, yn_test)
    print("Aporte de los signos vitales al triaje:", aporte)

    # ---------------- Modelo final con todos los casos ----------------
    X_all, yn_all, yg_all = expandir(casos, range(len(casos)), random.Random(SEMILLA + 1))
    Xd_all = list(X_all)
    agregar_reales(reales, X_all, yn_all, Xd_all, yg_all, REPETICIONES_CASO_REAL)
    triaje_final = crear_pipeline("triaje").fit(X_all, yn_all)
    diferencial_final = crear_pipeline("diferencial").fit(Xd_all, yg_all)

    # Los casos reales con diagnostico reconocido tambien se suman a la base de casos parecidos
    casos = casos + [(c["registro"]["especie"], None, None, c["registro"]["sintomas"], c["nivel"],
                      c["diagnostico"], c["grupo"]) for c in reales if c["grupo"]]

    # Base de casos para sugerir el diagnostico especifico mas parecido
    registros_casos = [construir_registro(c[0], sintomas=c[3]) for c in casos]
    vectorizador_casos = TfidfVectorizer(ngram_range=(1, 2), strip_accents="unicode", lowercase=True, sublinear_tf=True)
    matriz_casos = vectorizador_casos.fit_transform([r["sintomas"] for r in registros_casos])

    metadata = {
        "version": 2,
        "clases": clases,
        "grupos_diferenciales": sorted(set(yg_all)),
        "especies": list(ESPECIES),
        "casos_base": len(casos),
        "registros_entrenamiento": len(X_all),
        "casos_reales": len(reales),
        "accuracy": accuracy,
        "timestamp": datetime.now(timezone.utc).isoformat(timespec="seconds"),
    }
    joblib.dump({
        "triaje": triaje_final,
        "diferencial": diferencial_final,
        "casos": {
            "especies": [normalizar_especie(c[0]) for c in casos],
            "sintomas": [c[3] for c in casos],
            "niveles": [c[4] for c in casos],
            "diagnosticos": [c[5] for c in casos],
            "grupos": [c[6] for c in casos],
        },
        "casos_vectorizador": vectorizador_casos,
        "casos_matriz": matriz_casos,
        "metadata": metadata,
    }, MODEL_PATH + ".tmp", compress=3)
    # Escritura atomica: app.py recarga el .pkl al detectar el cambio y no debe leerlo a medias.
    os.replace(MODEL_PATH + ".tmp", MODEL_PATH)
    print(f"\nModelo guardado en: {MODEL_PATH}")

    metricas = {
        "accuracy": round(accuracy, 4),
        "total_muestras": len(X_train) + len(X_test),
        "muestras_entrenamiento": len(X_train),
        "muestras_evaluacion": len(X_test),
        "casos_base": len(casos),
        "casos_base_evaluacion": len(idx_test),
        "clases": clases,
        "matriz_confusion": cm.tolist(),
        "reporte_clasificacion": reporte,
        "accuracy_por_especie": por_especie,
        "diferencial": {
            "accuracy_top1": round(dif_top1, 4),
            "accuracy_top3": round(dif_top3, 4),
            "grupos": sorted(set(yg_all)),
        },
        "aporte_signos_vitales": aporte,
        "casos_reales": metricas_reales,
        "composicion_datos": {
            "casos_redactados": casos_redactados,
            "casos_reales": len(reales),
            "registros_sinteticos": len(X_train) + len(X_test) - registros_reales,
            "registros_reales": registros_reales,
            "repeticiones_caso_real": REPETICIONES_CASO_REAL,
        },
        "algoritmos": {"triaje": "Regresion Logistica", "diferencial": "Random Forest",
                       "diagnostico_especifico": "Similitud coseno TF-IDF sobre la base de casos"},
        "variables": ["sintomas (TF-IDF)", "especie", "edad", "peso", "temperatura",
                      "frecuencia_cardiaca", "frecuencia_respiratoria"],
        "nota_datos": ("Casos clinicos redactados a mano; signos vitales de entrenamiento generados de forma "
                       "sintetica segun el nivel de triaje y el rango normal de cada especie. La evaluacion usa "
                       "casos no vistos durante el entrenamiento."
                       + (f" Incluye {len(reales)} consultas reales finalizadas (urgencia y diagnostico "
                          "confirmados por el veterinario, signos vitales medidos); ver casos_reales.accuracy."
                          if reales else " Aun no incluye historias clinicas reales (casos_reales.csv).")),
        "timestamp": metadata["timestamp"],
    }
    with open(METRICS_PATH, "w", encoding="utf-8") as f:
        json.dump(metricas, f, indent=2, ensure_ascii=False)
    print(f"Metricas guardadas en: {METRICS_PATH}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Entrena el modelo de triaje y diagnostico diferencial.")
    parser.add_argument("--casos-reales", default=CASOS_REALES_PATH,
                        help="CSV generado por exportar_casos_reales.py (por defecto casos_reales.csv)")
    parser.add_argument("--sin-datos-reales", action="store_true",
                        help="Entrenar solo con los casos redactados a mano")
    args = parser.parse_args()
    entrenar_y_evaluar(None if args.sin_datos_reales else args.casos_reales)
