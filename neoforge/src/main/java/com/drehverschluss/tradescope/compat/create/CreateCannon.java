package com.drehverschluss.tradescope.compat.create;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.Stalls;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;

/**
 * The schematicannon of Create leaves out stalls. It would shoot each of the 30 parts for an item of its own, and in the end there would be a stall without an owner that
 * nobody could take down. Only by reflection, so nothing of Create is needed here.
 */
public final class CreateCannon {
    private CreateCannon() {}

    /** Once Create is loaded and the block exists. */
    public static void leaveOutStalls() {
        try {
            Object invalid = Class.forName("com.simibubi.create.content.schematics.requirement.ItemRequirement").getField("INVALID").get(null);
            Class<?> requirement = Class.forName("com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries$BlockRequirement");
            Object answer = Proxy.newProxyInstance(CreateCannon.class.getClassLoader(), new Class<?>[] {requirement}, (proxy, method, args) -> switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "Tradescope: no stalls";
                default -> invalid;
            });
            Object registry = Class.forName("com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries").getField("BLOCKS").get(null);
            Method register = Arrays.stream(Class.forName("com.simibubi.create.api.registry.SimpleRegistry").getMethods()).filter(method -> method.getName().equals("register")).findFirst().orElseThrow();
            register.invoke(registry, Stalls.block, answer);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            Constants.LOG.warn("The schematicannon of Create cannot be told to leave out market stalls: {}", e.toString());
        }
    }
}
