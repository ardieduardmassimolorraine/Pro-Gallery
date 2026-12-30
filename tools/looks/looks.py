# Los filtros de Pro Gallery. De aquí salen Looks.kt (python3 tools/looks/build.py) y la prueba en el navegador.
# Curvas: puntos entrada,salida de 0 a 255 (m = las tres a la vez).
def L(es, en, group, **kw):
    return dict(es=es, en=en, group=group, **kw)

GROUPS = [("Vivos", "Vivid"), ("Retrato", "Portrait"), ("Cine", "Cinema"), ("Película", "Film"), ("Clima", "Mood"), ("B y N", "B&W")]

S1 = [0,0, 64,48, 128,132, 192,214, 255,255]   # contraste medio
S2 = [0,0, 64,36, 128,130, 192,224, 255,255]   # contraste fuerte

LOOKS = [
  L("Original", "Original", -1),
  # vivos
  L("Vívido", "Vivid", 0, m=S1, sat=0.26, vib=0.35, clarity=0.2),
  L("HDR", "HDR", 0, m=[0,4, 40,70, 128,140, 210,205, 255,250], clarity=0.95, sat=0.18, vib=0.3),
  L("Cristal", "Crisp", 0, m=[0,0, 56,54, 128,150, 196,222, 255,255], b=[0,6, 128,136, 255,255], sat=0.1, vib=0.3, clarity=0.45),
  L("Tropical", "Tropical", 0, m=S1, r=[0,0, 128,134, 255,255], b=[0,30, 128,128, 255,235], sat=0.45, vib=0.25),
  L("Drama", "Drama", 0, m=S2, sat=-0.22, clarity=0.8, vignette=0.35),
  # retrato
  L("Retrato", "Portrait", 1, m=[0,10, 64,80, 128,150, 192,212, 255,252], r=[0,0, 128,136, 255,255], b=[0,0, 128,120, 255,248], bloom=0.18, clarity=-0.12),
  L("Porcelana", "Porcelain", 1, m=[0,30, 64,104, 128,170, 192,222, 255,253], sat=-0.14, bloom=0.45, high=(1.0,0.72,0.74,0.10), clarity=-0.25),
  L("Bronce", "Tan", 1, m=S1, r=[0,0, 128,150, 255,255], g=[0,0, 128,126, 255,250], b=[0,0, 128,104, 255,232], sat=0.06, vignette=0.2),
  L("Melocotón", "Peach", 1, m=[0,22, 128,150, 255,250], r=[0,14, 128,146, 255,255], b=[0,18, 128,128, 255,230], shadow=(0.55,0.3,0.55,0.10), high=(1.0,0.7,0.5,0.20), bloom=0.2),
  # cine
  L("Cine", "Cinema", 2, m=S1, shadow=(0.0,0.62,0.72,0.34), high=(1.0,0.58,0.22,0.24), sat=0.05, vignette=0.22),
  L("Estreno", "Blockbuster", 2, m=S2, shadow=(0.0,0.5,0.8,0.48), high=(1.0,0.52,0.1,0.36), clarity=0.4, vignette=0.3),
  L("Neón", "Neon", 2, m=S1, shadow=(0.45,0.05,0.9,0.42), high=(0.1,0.85,1.0,0.22), sat=0.4, vib=0.2, bloom=0.4),
  L("Esmeralda", "Emerald", 2, m=S1, r=[0,0, 128,112, 255,245], b=[0,6, 128,120, 255,232], shadow=(0.05,0.55,0.35,0.28), high=(0.9,1.0,0.6,0.12), sat=-0.12, vignette=0.3),
  L("Desierto", "Desert", 2, m=[0,12, 64,60, 192,206, 255,250], shadow=(0.25,0.42,0.45,0.22), high=(1.0,0.68,0.3,0.34), sat=-0.2, clarity=0.3),
  # película
  L("Dorado", "Golden", 3, m=[0,16, 64,68, 128,140, 192,210, 255,248], r=[0,6, 128,142, 255,255], b=[0,0, 128,100, 255,218], sat=0.1, grain=0.22),
  L("Fuji", "Fuji", 3, m=[0,14, 64,62, 192,200, 255,246], g=[0,4, 128,134, 255,252], shadow=(0.0,0.55,0.45,0.20), high=(1.0,0.78,0.72,0.10), sat=-0.06, grain=0.2),
  L("Instantánea", "Instant", 3, m=[0,44, 64,82, 128,140, 192,196, 255,235], r=[0,0, 128,134, 255,252], b=[0,28, 128,130, 255,222], shadow=(0.1,0.5,0.6,0.18), sat=-0.14, vignette=0.34, grain=0.25),
  L("Años 90", "90s", 3, m=[0,34, 96,100, 192,200, 255,240], shadow=(0.6,0.15,0.6,0.30), high=(1.0,0.9,0.35,0.24), sat=-0.08, grain=0.5, bloom=0.2),
  L("Mate", "Matte", 3, m=[0,58, 64,84, 128,132, 192,188, 255,228], sat=-0.18),
  # clima
  L("Atardecer", "Sunset", 4, m=S1, r=[0,8, 128,160, 255,255], g=[0,0, 128,122, 255,244], b=[0,16, 128,100, 255,205], high=(1.0,0.45,0.25,0.22), shadow=(0.5,0.15,0.55,0.18), sat=0.15, vignette=0.2),
  L("Hora azul", "Blue hour", 4, m=[0,0, 128,116, 255,246], r=[0,0, 128,104, 255,240], b=[0,22, 128,158, 255,255], shadow=(0.1,0.25,0.9,0.30), sat=0.08),
  L("Otoño", "Autumn", 4, m=S1, r=[0,0, 128,152, 255,255], g=[0,0, 128,120, 255,246], b=[0,0, 128,90, 255,215], sat=0.12, vib=-0.1, vignette=0.25),
  L("Invierno", "Winter", 4, m=[0,14, 64,82, 128,152, 192,216, 255,255], r=[0,0, 128,112, 255,248], b=[0,14, 128,148, 255,255], sat=-0.22, clarity=0.2),
  L("Pastel", "Pastel", 4, m=[0,60, 64,116, 128,168, 192,214, 255,248], b=[0,8, 128,136, 255,252], high=(1.0,0.65,0.8,0.14), sat=-0.05, vib=0.2, bloom=0.2),
  # blanco y negro
  L("B&N", "B&W", 5, mono=(0.3,0.6,0.1), m=S1),
  L("Noir", "Noir", 5, mono=(0.45,0.5,0.05), m=[0,0, 72,26, 128,112, 190,224, 255,255], vignette=0.55, clarity=0.5, grain=0.2),
  L("Plata", "Silver", 5, mono=(0.25,0.65,0.1), m=[0,26, 64,96, 128,160, 192,218, 255,252], bloom=0.3),
  L("Carbón", "Charcoal", 5, mono=(0.6,0.35,0.05), m=[0,0, 80,30, 140,130, 200,220, 255,248], clarity=1.0, grain=0.55),
  L("Sepia", "Sepia", 5, mono=(0.3,0.59,0.11), r=[0,24, 128,158, 255,255], g=[0,14, 128,128, 255,236], b=[0,6, 128,94, 255,200], vignette=0.3, grain=0.15),
]
