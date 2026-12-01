import { api } from '../lib/api.js';
import { errorToast, fmtDate, h, mount, toast } from '../lib/ui.js';

const PLAN_COPY = {
  FREE: { title: 'Free', blurb: 'Try the workflow on a site or two.' },
  PRO: { title: 'PRO', blurb: 'For field teams running regular monitoring.' },
};

function loadRazorpay() {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://checkout.razorpay.com/v1/checkout.js';
    s.onload = resolve;
    s.onerror = () => reject(new Error('Could not load Razorpay checkout'));
    document.head.append(s);
  });
}

export async function billingView() {
  const [plans, sub, me] = await Promise.all([
    api.publicGet('/api/plans'), api.get('/api/billing/subscription'), api.get('/api/me'),
  ]);

  async function upgrade(plan) {
    try {
      const c = await api.post('/api/billing/checkout', { plan });
      if (c.provider === 'dev') {
        await api.post('/api/billing/confirm', { razorpay_subscription_id: c.subscriptionId, razorpay_payment_id: 'dev', razorpay_signature: 'dev' });
        toast('PRO activated (dev billing)', 'ok');
        return billingView();
      }
      await loadRazorpay();
      const rzp = new window.Razorpay({
        ...c.clientConfig,
        theme: { color: '#2f6b4f' },
        handler: async (resp) => {
          try {
            await api.post('/api/billing/confirm', resp);
            toast('Welcome to PRO!', 'ok');
            billingView();
          } catch (e) { errorToast(e); }
        },
      });
      rzp.open();
    } catch (e) { errorToast(e); }
  }

  async function cancel() {
    try {
      await api.post('/api/billing/cancel');
      toast('Subscription cancelled; PRO stays on until the end of the paid period', 'ok');
      billingView();
    } catch (e) { errorToast(e); }
  }

  const row = (label, value) => h('li', {}, h('span', {}, label), h('strong', {}, value));
  mount(h('section', { class: 'page' },
    h('h1', {}, 'Your plan'),
    h('p', { class: 'muted' }, `You're on ${sub.effectivePlan}. This month: ${me.usage.processingJobsThisMonth} of `,
      `${me.limits.processingJobsPerMonth} processing jobs · ${me.usage.projects} of ${me.limits.maxProjects} projects.`,
      sub.status === 'CANCELLED' && sub.currentPeriodEnd ? ` PRO ends ${fmtDate(sub.currentPeriodEnd)}.` : '',
      sub.status === 'HALTED' ? ' Your last renewal payment failed; update your payment method in Razorpay.' : ''),
    h('div', { class: 'grid plans' }, ...plans.map(({ plan, limits }) => {
      const current = sub.effectivePlan === plan;
      return h('div', { class: `card plan ${current ? 'current' : ''}` },
        h('h2', {}, PLAN_COPY[plan]?.title || plan),
        h('p', { class: 'price' }, limits.priceInrPerMonth ? `₹${limits.priceInrPerMonth}` : '₹0', h('small', {}, ' / month')),
        h('p', { class: 'muted' }, PLAN_COPY[plan]?.blurb || ''),
        h('ul', { class: 'limits' },
          row('Projects', limits.maxProjects), row('Processing jobs / month', limits.processingJobsPerMonth),
          row('Images per survey', limits.maxImagesPerSurvey), row('3D textured models', limits.model3d ? 'Yes' : 'No'),
          row('Collaborators per project', limits.maxCollaboratorsPerProject || 'None')),
        current
          ? (plan !== 'FREE' && sub.status === 'ACTIVE' ? h('button', { onclick: cancel }, 'Cancel subscription') : h('p', { class: 'badge' }, 'Current plan'))
          : plan !== 'FREE' ? h('button', { class: 'primary', onclick: () => upgrade(plan) }, `Upgrade to ${plan}`) : null);
    }))));
}
