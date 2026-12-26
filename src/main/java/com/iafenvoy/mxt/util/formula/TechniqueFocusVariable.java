package com.iafenvoy.mxt.util.formula;

import com.iafenvoy.mxt.runtime.cultivation.TechniqueFocus;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaVariable;

import java.util.Set;

public final class TechniqueFocusVariable implements FormulaVariable {
    @Override
    public Set<String> names() {
        return Set.of("focus_level");
    }

    @Override
    public double value(String key, String suffix, FormulaContext context) {
        if (!suffix.isEmpty() || context.resource() == null || context.caster() == null) return Double.NaN;
        return TechniqueFocus.level(context.caster(), HolderHelper.id(context.resource()));
    }
}
