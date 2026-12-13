import { api } from '../api.js';
import { renderLedger } from './ledger.js';
import { auth } from '../auth.js';
import { alert } from '../ui.js';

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
        section.innerHTML = '<h1>Проживание</h1><div class="housing-actions">' +
            form('Пригласить жильца', emailField, 'Пригласить') +
            form('Начислить плату за месяц', emailField + field('Месяц', 'period', 'month') +
                field('Сумма, ₽', 'amount', 'number', 'min="0.01" max="9999999999.99" step="0.01"'), 'Начислить') +
            '</div><section class="ledger"></section>';
        const reload = renderLedger(section.querySelector('.ledger'));
        const [invite, bill] = section.querySelectorAll('form');
        onSubmit(invite, async data => {
            await api.post('/housing/admin/invitations', data);
            return 'Приглашение доступно в личном кабинете жильца.';
        });
        onSubmit(bill, async ({email, period, amount}) => {
            await api.post('/housing/admin/bills', {email, period, kopecks: Math.round(Number(amount) * 100)});
            reload();
            return 'Начисление появилось у жильца.';
        });
        return;
    }
    if (params.bill && /^[a-f0-9-]{36}$/i.test(params.bill)) {
        location.replace('#/payment?bill=' + params.bill);
        return;
    }
    async function load() {
        const {residency} = await api.get('/housing');
        section.innerHTML = '<h1>Проживание</h1><div role="status"></div>';
        if (residency === 'INVITED') {
            section.insertAdjacentHTML('beforeend', '<button class="btn btn-primary">Принять приглашение жильца</button>');
            section.querySelector('button').onclick = async event => {
                const button = event.currentTarget;
                button.disabled = true;
                try {
                    await api.post('/housing/accept');
                    await load();
                } catch (error) {
                    section.querySelector('[role=status]').textContent = error.message;
                    button.disabled = false;
                }
            };
        } else {
            const message = residency === 'ACCEPTED' ? 'Приглашение принято.' :
                'Здесь появится приглашение от администрации общежития.';
            section.insertAdjacentHTML('beforeend', `<p>${message}</p>`);
        }
        section.insertAdjacentHTML('beforeend', '<p class="mt-3"><a href="#/payment">Перейти к оплате проживания →</a></p>');
    }
    load().catch(error => { section.innerHTML = alert('danger', error.message); });
}
