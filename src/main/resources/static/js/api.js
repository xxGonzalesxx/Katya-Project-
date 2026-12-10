async function request(method, path, body, options = {}) {
    const headers = {};
    if (method !== 'GET') {
        const csrf = await request('GET', '/auth/csrf');
        headers[csrf.headerName] = csrf.token;
    }
    const form = body instanceof URLSearchParams;
    if (body !== undefined && !form) headers['Content-Type'] = 'application/json';
    const response = await fetch('/api' + path, {
        method, headers, credentials: 'same-origin',
        signal: options.signal ?? AbortSignal.timeout(10000),
        body: form ? body : JSON.stringify(body)
    });
    if (!response.ok) {
        const messages = {
            400: 'Проверьте заполнение полей и длину текста.',
            401: path === '/auth/login' ? 'Проверьте email и пароль.' : 'Требуется вход.',
            403: 'Сервер отклонил запрос. Проверьте права или войдите снова.',
            404: 'Запись не найдена.',
            409: 'Действие недоступно для текущего состояния записи.',
            410: 'Ссылка уже использована или срок её действия истёк.',
            429: 'Слишком много запросов. Попробуйте позже.',
            502: 'Шлюз не подтвердил операцию. Проверьте статус начисления.',
            503: 'Внешняя служба недоступна или ещё не настроена.'
        };
        const error = new Error(messages[response.status] || 'Не удалось выполнить запрос.');
        error.status = response.status;
        throw error;
    }
    return response.status === 204 ? null : response.json();
}

export const api = {
    get: (path, options) => request('GET', path, undefined, options),
    post: (path, body) => request('POST', path, body),
    put: (path, body) => request('PUT', path, body),
    delete: path => request('DELETE', path)
};
