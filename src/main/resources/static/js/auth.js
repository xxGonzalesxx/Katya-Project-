import { api } from './api.js';

export const auth = {
    user: null,
    isLoggedIn() { return Boolean(this.user); },
    isAdmin() { return this.user?.role === 'ADMIN'; },
    async refresh() {
        try {
            this.user = await api.get('/auth/me');
        } catch (error) {
            this.user = null;
            if (error.status !== 401) throw error;
        }
    },
    async login(email, password) {
        await api.post('/auth/login', new URLSearchParams({email, password}));
        await this.refresh();
    },
    async logout() {
        await api.post('/auth/logout');
        this.user = null;
    }
};
