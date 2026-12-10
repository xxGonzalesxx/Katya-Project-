import { api } from '../api.js';
import { escapeHtml, skeletonCards, emptyState } from '../ui.js';

export function renderHome(container) {
    const today = new Date().toLocaleDateString('ru-RU', {
        weekday: 'long', day: 'numeric', month: 'long'
    });
    container.innerHTML = `
        <header class="board-header">
            <div class="board-heading">
                <p class="board-date">${today}</p>
                <h1>Доска<br>общежития</h1>
            </div>
            <div class="facade" aria-hidden="true"><i></i><i></i><i></i></div>
        </header>
        <div class="board-layout">
            <section aria-labelledby="latest-title">
                <div class="board-section">
                    <h2 id="latest-title">Последние объявления</h2>
                    <a href="#/news">Вся лента →</a>
                </div>
                <div id="home-news-feed">${skeletonCards(2)}</div>
            </section>
            <aside class="rules-note">
                <h2>Правила проживания</h2>
                <p>Когда можно пригласить гостей, в какие часы соблюдать тишину и кто отвечает за порядок на кухне.</p>
                <a href="#/rules">Открыть правила →</a>
            </aside>
        </div>`;
    loadRecentNews();
}

async function loadRecentNews() {
    const feed = document.getElementById('home-news-feed');
    if (!feed) return;

    try {
        const data = await api.get('/news');
        // Если пользователь уже ушел с главной пока шел запрос — ничего не делаем
        if (!document.body.contains(feed)) return;

        const items = Array.isArray(data) ? data.slice(0, 2) : [];

        if (items.length === 0) {
            feed.innerHTML = emptyState('Объявлений пока нет.');
            return;
        }

        feed.innerHTML = `
            <div class="board-feed">
                ${items.map(item => `
                    <div class="board-item">
                        <div class="card h-100 p-3">
                            <div class="card-body d-flex flex-column">
                                <div class="d-flex justify-content-between align-items-start gap-2 mb-2">
                                    <h6 class="fw-bold mb-0">${escapeHtml(item.title)}</h6>
                                    ${item.createdAt ? `<span class="text-muted-sm text-nowrap">${new Date(item.createdAt).toLocaleDateString('ru-RU')}</span>` : ''}
                                </div>
                                <p class="text-muted-sm mb-3 flex-grow-1">
                                    ${escapeHtml((item.content || item.text || '').slice(0, 120))}${(item.content || item.text || '').length > 120 ? '...' : ''}
                                </p>
                                <a href="#/news" class="small fw-semibold text-decoration-none">Читать полностью &rarr;</a>
                            </div>
                        </div>
                    </div>
                `).join('')}
            </div>
        `;
    } catch {
        if (document.body.contains(feed)) {
            feed.innerHTML = emptyState('Не удалось загрузить ленту новостей');
        }
    }
}
