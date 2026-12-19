package ru.politech.pump.token;

/** Источник токена авторизации (password в CONNECT). */
public interface TokenProvider {

    /** Текущий токен. */
    String currentToken();

    /** Фиксирует, что брокер отклонил авторизацию — перед следующим подключением нужен новый токен. */
    void markAuthRejected();

    /** Если был отказ авторизации и обновление возможно — получает новый токен; при ошибке оставляет прежний. */
    void refreshIfNeeded();
}
