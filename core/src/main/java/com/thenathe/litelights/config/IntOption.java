package com.thenathe.litelights.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

/**
 * A whole number between {@code min} and {@code max}, moving in steps of {@code step} from
 * {@code min}. Shown as a slider, or as buttons when it has three values or fewer, or as a field the
 * player types into when built with {@link Builder#typed}.
 */
public final class IntOption extends Option<Integer> {
    private final int min;
    private final int max;
    private final int step;
    private final ValueFormat format;
    private final IntUnaryOperator typedRounding;
    private final Supplier<Component> detail;

    private IntOption(Builder builder) {
        super(builder);
        if (builder.min > builder.max || builder.step < 1) {
            throw new IllegalArgumentException(builder.toString());
        }
        this.min = builder.min;
        this.max = builder.max;
        this.step = builder.step;
        this.format = builder.format;
        this.typedRounding = builder.typedRounding;
        this.detail = builder.detail;
        checkDefault();
    }

    public static Builder builder(String id, int defaultValue, int min, int max, int step) {
        return new Builder(id, defaultValue, min, max, step);
    }

    public int min() {
        return min;
    }

    public int max() {
        return max;
    }

    public int step() {
        return step;
    }

    public ValueFormat format() {
        return format;
    }

    /** The value as a primitive, for hot paths. */
    public int value() {
        return get();
    }

    /** Whether the screen shows a field to type the number into instead of a slider. */
    public boolean typed() {
        return typedRounding != null;
    }

    /** What a typed number becomes before it is set (only for {@link #typed()} options). */
    public int roundTyped(int typed) {
        return typedRounding == null ? typed : typedRounding.applyAsInt(typed);
    }

    /** A line under the row, asked for every time the row is drawn, or null for none. */
    public Component detail() {
        return detail == null ? null : detail.get();
    }

    /** How many values the option can take. */
    public int valueCount() {
        return (max - min) / step + 1;
    }

    @Override
    protected Integer normalize(Integer candidate) {
        int clamped = Math.clamp(candidate, min, max);
        int steps = Math.round((clamped - min) / (float) step);
        return Math.min(max, min + steps * step);
    }

    @Override
    protected Integer read(JsonElement element) {
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            double number = element.getAsDouble();
            if (Double.isFinite(number)) {
                return (int) Math.round(Math.clamp(number, Integer.MIN_VALUE, Integer.MAX_VALUE));
            }
        }
        throw new IllegalArgumentException("not a number: " + element);
    }

    @Override
    protected JsonElement write(Integer stored) {
        return new JsonPrimitive(stored);
    }

    public static final class Builder extends Option.Builder<Integer, IntOption, Builder> {
        private final int min;
        private final int max;
        private final int step;
        private ValueFormat format = ValueFormat.PLAIN;
        private IntUnaryOperator typedRounding;
        private Supplier<Component> detail;

        private Builder(String id, int defaultValue, int min, int max, int step) {
            super(id, defaultValue);
            this.min = min;
            this.max = max;
            this.step = step;
        }

        public Builder format(ValueFormat format) {
            this.format = format;
            return this;
        }

        /**
         * Shows a field the player types the number into. What they type goes through
         * {@code rounding} when they leave the field, and the field then shows the result.
         */
        public Builder typed(IntUnaryOperator rounding) {
            this.typedRounding = rounding;
            return this;
        }

        /** A line under the row (the memory a size takes), asked for each time the row is drawn. */
        public Builder detail(Supplier<Component> line) {
            this.detail = line;
            return this;
        }

        @Override
        public IntOption build() {
            return new IntOption(this);
        }

        @Override
        public String toString() {
            return "IntOption.Builder[min=" + min + ", max=" + max + ", step=" + step + "]";
        }
    }
}
