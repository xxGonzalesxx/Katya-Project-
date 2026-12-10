import { api } from '../api.js';
import { auth } from '../auth.js';
import { escapeHtml, alert } from '../ui.js';

function field(label, name, type, attrs = '') {
    return `<label class="form-label d-block">${label}<input class="form-control" name="${name}" type="${type}" required ${attrs}></label>`;
}

function form(title, fields, action) {
    return `<form class="card p-3 mb-3"><h2 class="h4">${title}</h2>${fields}
        <button class="btn btn-primary align-self-start">${action}</button><div role="status"></div></form>`;
}

function onSubmit(element, handler) {
    element.addEventListener('submit', async event => {
        event.preventDefault();
        const button = element.querySelector('button');
        const status = element.querySelector('[role=status]');
        button.disabled = true;
        try {
            const message = await handler(Object.fromEntries(new FormData(element)));
            if (message) status.textContent = message;
        } catch (error) {
            status.textContent = error.message;
        } finally {
            button.disabled = false;
        }
    });
}

const emailField = field('Электронная почта', 'email', 'email', 'maxlength="255" autocomplete="email"');
export function renderRegistration(container) {
    container.innerHTML = form('Регистрация по почте', emailField, 'Получить ссылку');
    onSubmit(container.querySelector('form'), async data => {
        await api.post('/registration', data);
        return 'Если адрес свободен, на него отправлена ссылка. Она действует 30 минут.';
    });
}

export function renderConfirmation(container, params) {
    container.innerHTML = form('Подтверждение почты', field('Пароль для DormHub', 'password', 'password',
        'minlength="8" maxlength="72" autocomplete="new-password"'), 'Подтвердить и создать аккаунт');
    onSubmit(container.querySelector('form'), async data => {
        await api.post('/registration/confirm', { ...data, token: params.token });
        history.replaceState(null, '', '/#/login');
        window.dispatchEvent(new HashChangeEvent('hashchange'));
    });
}

export function renderHousing(container, params) {
    const section = document.createElement('section');
    container.replaceChildren(section);
    if (auth.isAdmin()) {
        section.innerHTML = '<h1>Проживание</h1>' +
            form('Пригласить жильца', emailField, 'Пригласить') +
            form('Начислить плату за месяц', emailField + field('Месяц', 'period', 'month') +
                field('Сумма, ₽', 'amount', 'number', 'min="0.01" max="9999999999.99" step="0.01"'), 'Начислить');
        const [invite, bill] = section.querySelectorAll('form');
        onSubmit(invite, async data => {
            await api.post('/housing/admin/invitations', data);
            return 'Приглашение доступно в личном кабинете жильца.';
        });
        onSubmit(bill, async ({email, period, amount}) => {
            await api.post('/housing/admin/bills', {email, period, kopecks: Math.round(Number(amount) * 100)});
            return 'Начисление появилось у жильца.';
        });
        return;
    }
    const labels = {OPEN:'К оплате', PENDING:'Ожидает оплаты', PAID:'Оплачено', CLOSED:'Заказ закрыт'};
    const money = new Intl.NumberFormat('ru-RU', {style:'currency', currency:'RUB'});
    async function load() {
        const {residency, bills} = await api.get('/housing');
        section.innerHTML = '<h1>Проживание</h1><div role="status"></div>';
        if (residency === 'NONE') {
            section.insertAdjacentHTML('beforeend', '<p>Здесь появится приглашение от администрации общежития.</p>');
        } else if (residency === 'INVITED') {
            section.insertAdjacentHTML('beforeend', '<button class="btn btn-primary" data-action="accept">Принять приглашение жильца</button>');
        } else {
            section.insertAdjacentHTML('beforeend', '<h2 class="h4">Начисления</h2>' + (bills.length ? bills.map(b => `
                <article class="card p-3 mb-3" data-id="${escapeHtml(b.id)}">
                    <h3 class="h5">Проживание за ${escapeHtml(b.period)}</h3>
                    <p>${money.format(b.kopecks / 100)} · ${escapeHtml(labels[b.state])}</p>
                    <div class="d-flex flex-wrap gap-2">
                    ${['OPEN','PENDING'].includes(b.state) ? '<button class="btn btn-primary" data-action="checkout">Оплатить в тестовом Сбере</button>' : ''}
                    <button class="btn btn-outline-secondary" data-action="refresh">Проверить статус</button></div>
                </article>`).join('') : '<p>Начислений пока нет.</p>'));
        }
    }
    function failure(error) {
        const output = section.querySelector('[role=status]') ?? section;
        output.innerHTML = alert('danger', error.message);
    }
    section.addEventListener('click', async event => {
        const button = event.target.closest('button[data-action]');
        if (!button) return;
        button.disabled = true;
        const id = button.closest('[data-id]')?.dataset.id;
        try {
            if (button.dataset.action === 'checkout') {
                const payment = await api.post(`/housing/${id}/checkout`);
                location.assign(payment.url);
            } else {
                await api.post(id ? `/housing/${id}/refresh` : '/housing/accept');
                await load();
            }
        } catch (error) { failure(error); } finally { button.disabled = false; }
    });
    async function open() {
        await load();
        if (params.bill && /^[a-f0-9-]{36}$/i.test(params.bill)) {
            await api.post(`/housing/${params.bill}/refresh`);
            await load();
        }
    }
    open().catch(failure);
}
