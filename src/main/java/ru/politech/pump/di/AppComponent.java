package ru.politech.pump.di;

import dagger.Component;
import jakarta.inject.Singleton;
import ru.politech.pump.config.Config;
import ru.politech.pump.session.impl.StatusClient;
import ru.politech.pump.session.impl.Watchdog;

import java.util.concurrent.ScheduledExecutorService;

/** Граф зависимостей приложения; реализацию (DaggerAppComponent) генерирует Dagger на этапе компиляции. */
@Singleton
@Component(modules = AppModule.class)
public interface AppComponent {

    Config config();

    StatusClient statusClient();

    Watchdog watchdog();

    ScheduledExecutorService scheduler();
}
