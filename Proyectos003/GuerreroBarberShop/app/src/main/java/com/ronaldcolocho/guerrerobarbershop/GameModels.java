package com.ronaldcolocho.guerrerobarbershop;

/**
 * Data models for the GAME loyalty system.
 * All classes are immutable-friendly POJOs for Firestore serialization.
 */
public final class GameModels {

    private GameModels() {} // utility class, no instantiation

    // ── Level ──────────────────────────────────────────────
    public static final class Level {
        public String id;
        public String nombre;       // "Bronce", "Plata", "Oro", "Diamante"
        public int rangoMin;
        public int rangoMax;
        public int descuento;       // percentage
        public String color;        // hex color string
        public String icono;        // drawable resource name

        public Level() {} // Firestore needs no-arg constructor

        public Level(String id, String nombre, int rangoMin, int rangoMax, int descuento, String color, String icono) {
            this.id = id;
            this.nombre = nombre;
            this.rangoMin = rangoMin;
            this.rangoMax = rangoMax;
            this.descuento = descuento;
            this.color = color;
            this.icono = icono;
        }

        /** Check if a point count falls within this level's range. */
        public boolean contains(int puntos) {
            return puntos >= rangoMin && puntos <= rangoMax;
        }
    }

    // ── User Points (stored in usuarios/{uid}) ─────────────
    public static final class UserPoints {
        public int puntos;
        public String nivel;        // level name
        public int visitasDelMes;
        public int visitasTotales;
        public int premiosCanjeados;

        public UserPoints() {}

        public UserPoints(int puntos, String nivel) {
            this.puntos = puntos;
            this.nivel = nivel;
            this.visitasDelMes = 0;
            this.visitasTotales = 0;
            this.premiosCanjeados = 0;
        }
    }

    // ── Visit ──────────────────────────────────────────────
    public static final class Visit {
        public String id;
        public String uid;
        public String nombre;
        public String foto;
        public String fecha;
        public String hora;
        public String sucursal;
        public String adminQueValido;
        public int puntosOtorgados;
        public String tokenQR;

        public Visit() {}

        public Visit(String uid, String nombre, String fecha, String hora, int puntosOtorgados, String tokenQR) {
            this.uid = uid;
            this.nombre = nombre;
            this.fecha = fecha;
            this.hora = hora;
            this.puntosOtorgados = puntosOtorgados;
            this.tokenQR = tokenQR;
        }
    }

    // ── Points History ─────────────────────────────────────
    public static final class PointsHistory {
        public String id;
        public String uid;
        public int puntos;
        public String motivo;       // "visita", "ruleta", "cumpleaños", "promocion"
        public String fecha;

        public PointsHistory() {}
    }

    // ── Reward ─────────────────────────────────────────────
    public static final class Reward {
        public String id;
        public String nombre;
        public String descripcion;
        public String imagen;
        public int puntosRequeridos;
        public int cantidad;
        public String fechaExpiracion;
        public boolean activo;

        public Reward() {}
    }

    // ── Reward Redemption ──────────────────────────────────
    public static final class RewardRedemption {
        public String id;
        public String uid;
        public String rewardId;
        public String nombrePremio;
        public int puntosGastados;
        public String fecha;

        public RewardRedemption() {}
    }

    // ── Roulette Reward ────────────────────────────────────
    public static final class RouletteReward {
        public String id;
        public String nombre;
        public int puntos;          // 0 = no points
        public int descuento;       // 0 = no discount
        public double probabilidad; // 0.0 – 1.0
        public String imagen;
        public int cantidadMaxima;
        public int entregados;

        public RouletteReward() {}
    }

    // ── Loyalty Settings ───────────────────────────────────
    public static final class LoyaltySettings {
        public VisitPoints visitas;
        public BonusPoints bonificaciones;
        public EventPoints eventos;
        public RouletteLimits ruleta;

        public LoyaltySettings() {}

        public static final class VisitPoints {
            public int primera;
            public int segundaDelMes;
            public int terceraDelMes;

            public VisitPoints() {}
        }

        public static final class BonusPoints {
            public int _2visitas;   // "2visitas" in Firestore
            public int _4visitas;
            public int _8visitas;

            public BonusPoints() {}
        }

        public static final class EventPoints {
            public int cumpleaños;
            public int promociones;

            public EventPoints() {}
        }

        public static final class RouletteLimits {
            public int girosPorDia;
            public int girosPorSemana;
            public int girosPorMes;

            public RouletteLimits() {}
        }
    }

    // ── Ranking Entry ──────────────────────────────────────
    public static final class RankingEntry {
        public String uid;
        public String nombre;
        public String foto;
        public String nivel;
        public int puntos;
        public int rank;

        public RankingEntry() {}
    }
}