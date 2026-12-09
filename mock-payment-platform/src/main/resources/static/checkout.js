const form = document.querySelector('.payment-form');

if (form) {
    const buttons = [...form.querySelectorAll('button[type="submit"]')];
    const message = form.querySelector('.payment-error');
    let submitting = false;

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (submitting) return;

        const submitter = event.submitter ?? buttons[0];
        const action = submitter.getAttribute('formaction') ?? form.action;
        const originalLabel = submitter.textContent;
        submitting = true;
        buttons.forEach(button => { button.disabled = true; });
        submitter.textContent = '提交中…';
        message.hidden = true;

        try {
            const response = await fetch(action, { method: 'POST' });
            if (response.ok) {
                window.location.reload();
                return;
            }
            message.textContent = '未能确认支付，请刷新页面查看当前状态。';
        } catch {
            message.textContent = '连接失败，请刷新页面查看当前状态。';
        }

        message.hidden = false;
        submitting = false;
        buttons.forEach(button => { button.disabled = false; });
        submitter.textContent = originalLabel;
    });
}
