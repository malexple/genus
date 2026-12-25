(() => {
    const toggle = document.querySelector('[data-nav-toggle]');
    const sidebar = document.getElementById('app-sidebar');
    const backdrop = document.querySelector('[data-nav-close]');

    if (!toggle || !sidebar || !backdrop) {
        return;
    }

    const mobileQuery = window.matchMedia('(max-width: 860px)');
    let open = false;

    const setOpen = (next, restoreFocus = false) => {
        open = next && mobileQuery.matches;
        document.body.classList.toggle('nav-open', open);
        toggle.setAttribute('aria-expanded', String(open));
        toggle.setAttribute('aria-label', open ? 'Закрыть навигацию' : 'Открыть навигацию');
        backdrop.tabIndex = open ? 0 : -1;

        if (open) {
            sidebar.querySelector('a')?.focus();
        } else if (restoreFocus) {
            toggle.focus();
        }
    };

    toggle.addEventListener('click', () => setOpen(!open, open));
    backdrop.addEventListener('click', () => setOpen(false, true));

    document.addEventListener('keydown', (event) => {
        if (event.key === 'Escape' && open) {
            setOpen(false, true);
        }
    });

    sidebar.querySelectorAll('a').forEach((link) => {
        link.addEventListener('click', () => {
            if (mobileQuery.matches) {
                setOpen(false);
            }
        });
    });

    mobileQuery.addEventListener('change', () => setOpen(false));
})();
