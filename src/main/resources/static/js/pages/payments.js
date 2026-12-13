import { api } from '../api.js';
import { escapeHtml } from '../ui.js';

const money = new Intl.NumberFormat('ru-RU', {style: 'currency', currency: 'RUB'});
const labels = {OPEN: 'К оплате', PENDING: 'Ожидает оплаты', PAID: 'Оплачено', CLOSED: 'Заказ закрыт'};

function renderExample(panel, step = 'invoice') {
    const complete = step === 'complete';
    const confirm = step === 'confirm';
    panel.innerHTML = `
        <h2 tabindex="-1">${complete ? 'Учебная оплата завершена' : confirm ? 'Подтверждение' : 'Учебный счёт'}</h2>
        <p>Демонстрация без списания денег</p>
        <div class="payment-slip">
            ${complete ? '<span aria-hidden="true" class="payment-check">✓</span>' : ''}
            <p class="mb-1">Проживание · декабрь 2026</p>
            <strong>${money.format(1500)}</strong>
            <div class="payment-slip-foot">${complete ? 'Результат примера: оплачено' : confirm ? 'Подтвердите сумму учебного платежа' : 'Пример ежемесячного начисления'}</div>
        </div>
        <button class="btn btn-primary">${complete ? 'Начать заново' : confirm ? 'Подтвердить учебную оплату' : 'Показать оплату'}</button>
        ${confirm ? '<button class="btn btn-link">Отмена</button>' : ''}`;
    function change(next) {
        renderExample(panel, next);
        panel.querySelector('h2').focus();
    }
    panel.querySelector('.btn-primary').onclick = () => change(complete ? 'invoice' : confirm ? 'complete' : 'confirm');
    if (confirm) panel.querySelector('.btn-link').onclick = () => change('invoice');
}

export function renderPayments(container, params) {
    container.innerHTML = `<h1>Оплата проживания</h1>
        <div class="payment-layout">
            <section><h2>Мои начисления</h2><p role="status"></p><div class="bill-list">Загрузка…</div></section>
            <section class="payment-example" aria-label="Учебный пример"></section>
        </div>`;
    const list = container.querySelector('.bill-list');
    const status = container.querySelector('[role=status]');
    renderExample(container.querySelector('.payment-example'));

    async function load() {
        const {bills, residency} = await api.get('/housing');
        if (!bills.length) {
            list.innerHTML = residency === 'ACCEPTED' ? '<p>Начислений пока нет.</p>' :
                '<p>Начисления появятся после принятия приглашения и назначения платы.</p><a href="#/housing">Открыть раздел «Проживание»</a>';
            return [];
        }
        list.innerHTML = bills.map(b => `<article class="card p-3 mb-3" data-id="${escapeHtml(b.id)}">
            <h3 class="h5">Проживание за ${escapeHtml(b.period)}</h3>
            <p>${money.format(b.kopecks / 100)} · ${escapeHtml(labels[b.state])}</p>
            <div class="d-flex flex-wrap gap-2">
                ${b.canCheckout ? '<button class="btn btn-primary" data-action="checkout">Перейти в тестовый Сбер</button>' : ''}
                ${b.state === 'PENDING' ? '<button class="btn btn-outline-secondary" data-action="refresh">Проверить статус</button>' : ''}
                ${b.state === 'PENDING' && !b.canCheckout ? '<p>Ссылка не получена. Проверьте статус заказа или обратитесь к администратору.</p>' : ''}
                ${b.state === 'CLOSED' ? '<p>Для сверки обратитесь к администратору.</p>' : ''}
            </div></article>`).join('');
        return bills;
    }
    list.onclick = async event => {
        const button = event.target.closest('button[data-action]');
        if (!button) return;
        const id = button.closest('[data-id]').dataset.id;
        button.disabled = true;
        status.textContent = '';
        try {
            if (button.dataset.action === 'checkout') {
                const payment = await api.post(`/housing/${id}/checkout`);
                if (list.isConnected) location.assign(payment.url);
            } else {
                await api.post(`/housing/${id}/refresh`);
                await load();
            }
        } catch (error) {
            status.textContent = error.message;
            await load().catch(() => {});
        }
        finally { button.disabled = false; }
    };
    async function open() {
        const bills = await load();
        if (params.bill && bills.some(b => b.id === params.bill && b.state === 'PENDING') && /^[a-f0-9-]{36}$/i.test(params.bill)) {
            await api.post(`/housing/${params.bill}/refresh`);
            await load();
        }
    }
    open().catch(error => {
        if (list.textContent === 'Загрузка…') list.textContent = '';
        status.textContent = error.message;
    });
}
