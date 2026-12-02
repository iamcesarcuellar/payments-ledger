package com.iamcesarcuellar.ledger.testing;

import java.util.Comparator;
import org.junit.jupiter.api.ClassDescriptor;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.ClassOrdererContext;
import org.junit.jupiter.api.Order;

/**
 * The order of the test classes, the same on every machine (junit-platform.properties): first those with an
 * {@link Order}, the lowest first, then the rest by name. Without it the classes run in the order the file system lists
 * them, which differs from one machine to another. The classes that check the database's guarantees come first: they
 * attack the rows of the scenario as it was built, and other tests run the worker's jobs over the whole database
 * (folding balances, expiring holds, purging sessions), which change those rows.
 */
public final class RunOrder implements ClassOrderer {

    @Override
    public void orderClasses(ClassOrdererContext context) {
        context.getClassDescriptors()
                .sort(Comparator.comparingInt(RunOrder::order)
                        .thenComparing(descriptor -> descriptor.getTestClass().getName()));
    }

    private static int order(ClassDescriptor descriptor) {
        return descriptor.findAnnotation(Order.class).map(Order::value).orElse(Order.DEFAULT);
    }
}
