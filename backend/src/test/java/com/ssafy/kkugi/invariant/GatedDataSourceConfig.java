package com.ssafy.kkugi.invariant;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/** SQL과 커밋마다 {@link Interleaver#gate}를 거치게 DataSource를 감싼다. 조종받지 않는 스레드에는 영향이 없다. */
@TestConfiguration
class GatedDataSourceConfig {

    @Bean
    static BeanPostProcessor gatedDataSource() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource source && !(bean instanceof Gated)
                        ? new Gated(source)
                        : bean;
            }
        };
    }

    static final class Gated extends DelegatingDataSource {
        Gated(DataSource target) {
            super(target);
        }

        @Override
        public Connection getConnection() throws SQLException {
            Connection real = super.getConnection();
            return Interleaver.controlled() ? wrap(real) : real;
        }
    }

    private static Connection wrap(Connection real) {
        return proxy(
                Connection.class,
                (self, method, args) -> {
                    switch (method.getName()) {
                        case "commit" -> {
                            Interleaver.gate("COMMIT", real);
                            Object done = invoke(real, method, args);
                            Interleaver.gate("커밋 직후", real);
                            return done;
                        }
                        case "rollback" -> {
                            Interleaver.rolledBack(real);
                            return invoke(real, method, args);
                        }
                        case "close" -> {
                            Interleaver.closed(real);
                            return invoke(real, method, args);
                        }
                        case "prepareStatement", "prepareCall", "createStatement" -> {
                            Statement statement = (Statement) invoke(real, method, args);
                            return wrap(statement, real, args == null ? null : args[0]);
                        }
                        default -> {
                            return invoke(real, method, args);
                        }
                    }
                });
    }

    private static Statement wrap(Statement real, Connection connection, Object prepared) {
        Class<? extends Statement> type =
                real instanceof CallableStatement
                        ? CallableStatement.class
                        : real instanceof PreparedStatement
                                ? PreparedStatement.class
                                : Statement.class;
        return proxy(
                type,
                (self, method, args) -> {
                    if (method.getName().startsWith("execute")) {
                        Object sql = args != null && args.length > 0 ? args[0] : prepared;
                        Interleaver.gate(String.valueOf(sql), connection);
                    }
                    return invoke(real, method, args);
                });
    }

    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T)
                Proxy.newProxyInstance(
                        GatedDataSourceConfig.class.getClassLoader(),
                        new Class<?>[] {type},
                        handler);
    }
}
