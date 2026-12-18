package com.darkachli.screenask;

/** The fx-991ES PLUS tables: 40 scientific constants (SHIFT 7) and 40 unit conversions (SHIFT 8). */
final class CalcData {

    private CalcData() {
    }

    static final class Const {
        final String symbol, name;
        final double value;

        Const(String symbol, String name, double value) {
            this.symbol = symbol;
            this.name = name;
            this.value = value;
        }
    }

    /** CODATA 2014 values, as in the 2nd edition. */
    static final Const[] CONSTS = {
            new Const("mₚ", "proton mass", 1.672621898e-27),
            new Const("mₙ", "neutron mass", 1.674927471e-27),
            new Const("mₑ", "electron mass", 9.10938356e-31),
            new Const("mμ", "muon mass", 1.883531594e-28),
            new Const("a₀", "Bohr radius", 5.2917721067e-11),
            new Const("h", "Planck constant", 6.626070040e-34),
            new Const("μN", "nuclear magneton", 5.050783699e-27),
            new Const("μB", "Bohr magneton", 9.274009994e-24),
            new Const("ħ", "reduced Planck constant", 1.054571800e-34),
            new Const("α", "fine-structure constant", 7.2973525664e-3),
            new Const("rₑ", "classical electron radius", 2.8179403227e-15),
            new Const("λc", "Compton wavelength", 2.4263102367e-12),
            new Const("γₚ", "proton gyromagnetic ratio", 2.675221900e8),
            new Const("λcp", "proton Compton wavelength", 1.32140985396e-15),
            new Const("λcn", "neutron Compton wavelength", 1.31959090481e-15),
            new Const("R∞", "Rydberg constant", 10973731.568508),
            new Const("u", "atomic mass unit", 1.660539040e-27),
            new Const("μₚ", "proton magnetic moment", 1.4106067873e-26),
            new Const("μₑ", "electron magnetic moment", -9.284764620e-24),
            new Const("μₙ", "neutron magnetic moment", -9.6623650e-27),
            new Const("μμ", "muon magnetic moment", -4.49044826e-26),
            new Const("F", "Faraday constant", 96485.33289),
            new Const("e", "elementary charge", 1.6021766208e-19),
            new Const("Nᴀ", "Avogadro constant", 6.022140857e23),
            new Const("k", "Boltzmann constant", 1.38064852e-23),
            new Const("Vₘ", "molar volume of ideal gas", 2.2710947e-2),
            new Const("R", "molar gas constant", 8.3144598),
            new Const("C₀", "speed of light in vacuum", 299792458),
            new Const("C₁", "first radiation constant", 3.741771790e-16),
            new Const("C₂", "second radiation constant", 1.43877736e-2),
            new Const("σ", "Stefan–Boltzmann constant", 5.670367e-8),
            new Const("ε₀", "electric constant", 8.854187817e-12),
            new Const("μ₀", "magnetic constant", 1.2566370614e-6),
            new Const("Φ₀", "magnetic flux quantum", 2.067833831e-15),
            new Const("g", "standard gravity", 9.80665),
            new Const("G₀", "conductance quantum", 7.7480917310e-5),
            new Const("Z₀", "impedance of vacuum", 376.730313461),
            new Const("t", "Celsius temperature", 273.15),
            new Const("G", "Newtonian gravitational constant", 6.67408e-11),
            new Const("atm", "standard atmosphere", 101325),
    };

    static final class Conv {
        final String symbol;
        final double factor, offset; // result = value × factor + offset

        Conv(String symbol, double factor, double offset) {
            this.symbol = symbol;
            this.factor = factor;
            this.offset = offset;
        }

        double apply(double v) {
            return v * factor + offset;
        }
    }

    private static Conv[] pairs(Object... a) {
        // Each entry: symbol A▶B, symbol B▶A, how many B in one A.
        Conv[] out = new Conv[a.length / 3 * 2];
        for (int k = 0; k < a.length; k += 3) {
            double f = (Double) a[k + 2];
            out[k / 3 * 2] = new Conv((String) a[k], f, 0);
            out[k / 3 * 2 + 1] = new Conv((String) a[k + 1], 1 / f, 0);
        }
        return out;
    }

    static final Conv[] CONVS;

    static {
        Conv[] p = pairs(
                "in▶︎cm", "cm▶︎in", 2.54,
                "ft▶︎m", "m▶︎ft", 0.3048,
                "yd▶︎m", "m▶︎yd", 0.9144,
                "mile▶︎km", "km▶︎mile", 1.609344,
                "n mile▶︎m", "m▶︎n mile", 1852.0,
                "acre▶︎m²", "m²▶︎acre", 4046.856,
                "gal(US)▶︎ℓ", "ℓ▶︎gal(US)", 3.785412,
                "gal(UK)▶︎ℓ", "ℓ▶︎gal(UK)", 4.54609,
                "pc▶︎km", "km▶︎pc", 3.085678e13,
                "km/h▶︎m/s", "m/s▶︎km/h", 1 / 3.6,
                "oz▶︎g", "g▶︎oz", 28.34952,
                "lb▶︎kg", "kg▶︎lb", 0.4535924,
                "atm▶︎Pa", "Pa▶︎atm", 101325.0,
                "mmHg▶︎Pa", "Pa▶︎mmHg", 133.3224,
                "hp▶︎kW", "kW▶︎hp", 0.7457,
                "kgf/cm²▶︎Pa", "Pa▶︎kgf/cm²", 98066.5,
                "kgf•m▶︎J", "J▶︎kgf•m", 9.80665,
                "lbf/in²▶︎kPa", "kPa▶︎lbf/in²", 6.894757);
        CONVS = new Conv[40];
        System.arraycopy(p, 0, CONVS, 0, 36);
        CONVS[36] = new Conv("°F▶︎°C", 5.0 / 9, -32 * 5.0 / 9);
        CONVS[37] = new Conv("°C▶︎°F", 9.0 / 5, 32);
        CONVS[38] = new Conv("J▶︎cal", 1 / 4.1858, 0);
        CONVS[39] = new Conv("cal▶︎J", 4.1858, 0);
    }
}
