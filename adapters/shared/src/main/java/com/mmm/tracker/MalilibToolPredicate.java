package com.mmm.tracker;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Uses the installed MaLiLib's exact tool tags/items without linking an optional mod. */
final class MalilibToolPredicate
{
    private final MethodHandle isAnyTool;

    MalilibToolPredicate(Class<?> stackType)
    {
        MethodHandle predicate = null;
        try
        {
            Class<?> equipment = Class.forName("fi.dy.masa.malilib.util.EquipmentUtils", false,
                    MalilibToolPredicate.class.getClassLoader());
            predicate = MethodHandles.publicLookup()
                    .findStatic(equipment, "isAnyTool", MethodType.methodType(boolean.class, stackType))
                    .asType(MethodType.methodType(boolean.class, Object.class));
        }
        catch (ReflectiveOperationException | LinkageError | SecurityException ignored)
        {
            // Unknown items must not be treated as unrestricted on an incompatible installation.
        }
        isAnyTool = predicate;
    }

    boolean isTool(Object stack)
    {
        if (isAnyTool != null)
        {
            try
            {
                return (boolean) isAnyTool.invokeExact(stack);
            }
            catch (Throwable failure)
            {
                if (failure instanceof Error && !(failure instanceof LinkageError)) throw (Error) failure;
            }
        }
        return true;
    }
}
