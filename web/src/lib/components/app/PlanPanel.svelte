<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import RefreshCw from '@lucide/svelte/icons/refresh-cw';
	import Sparkles from '@lucide/svelte/icons/sparkles';
	import LimitList from '$lib/components/LimitList.svelte';
	import Busy from '$lib/components/app/Busy.svelte';
	import Notice from '$lib/components/app/Notice.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import { Button } from '$lib/components/ui/button';
	import type { AccountStatus } from '$lib/api/client';
	import { checkoutUrl } from '$lib/app/plan';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { PRO, formatCount, formatEuros } from '$lib/site/plans';

	// The account's plan (docs/PROTOCOL.md §6, Plans): Free or Pro, until when, what it uses of its caps, and, on a server that sells
	// Pro, the two ways to buy it. Stripe takes the payment and is where it's cancelled (Managed Payments: link.com), so there's no
	// cancel button here. [confirming] is the wait after coming back from Stripe: the plan changes once Stripe tells the server.
	// [failed] says the plan couldn't be read, with [onretry] to ask again. A server that sells nothing (self-hosted) never says
	// "paid" or "upgrade" to a Free account.
	let {
		status,
		failed,
		monthlyUrl,
		yearlyUrl,
		pausedCount,
		confirming,
		onretry
	}: {
		status: AccountStatus | null;
		failed: boolean;
		monthlyUrl: string | null;
		yearlyUrl: string | null;
		pausedCount: number;
		confirming: 'waiting' | 'done' | 'slow' | null;
		onretry: () => void;
	} = $props();

	const pro = $derived(status?.plan === 'pro');
	const sells = $derived(monthlyUrl !== null && yearlyUrl !== null);
	const ends = $derived(
		status?.plan_ends_at_ms == null
			? ''
			: new Date(status.plan_ends_at_ms).toLocaleDateString(dateLocale(), {
					day: 'numeric',
					month: 'long',
					year: 'numeric'
				})
	);
	const keptDays = PRO.keptHours / 24;
	const meta = $derived(sells || pro ? m.account_plan_panel_meta() : undefined);
</script>

{#snippet strong({ children }: Markup)}<b class="font-medium text-fg">{@render children?.()}</b>{/snippet}

<Panel label={m.account_plan_panel()} {meta} active={pro} id="plan" data-testid="plan-panel">
	<div class="grid gap-4">
		<h2 class="text-sm font-semibold">{m.account_plan_heading()}</h2>
		{#if status === null && failed}
			<Notice tone="danger" role="alert" data-testid="plan-failed">
				{m.account_plan_failed()}
				{#snippet action()}
					<Button variant="outline" size="sm" onclick={onretry}>
						<RefreshCw strokeWidth={1.5} aria-hidden="true" />
						{m.account_plan_retry()}
					</Button>
				{/snippet}
			</Notice>
		{:else if status === null}
			<Busy message={m.account_plan_loading()} />
		{:else}
			<p class="font-sans text-sm leading-relaxed text-fg-muted" data-testid="plan-status">
				{#if !pro}
					<ParaglideMessage message={m.account_plan_free} inputs={{}} {strong} />
				{:else if status.plan_granted}
					<ParaglideMessage message={m.account_plan_pro_granted} inputs={{}} {strong} />
				{:else if status.renews}
					<ParaglideMessage message={m.account_plan_pro_renews} inputs={{ date: ends }} {strong} />
				{:else}
					<ParaglideMessage message={m.account_plan_pro_ends} inputs={{ date: ends }} {strong} />
				{/if}
			</p>
			<LimitList
				label={m.account_plan_usage_label()}
				rows={[
					{
						name: m.account_plan_topics(),
						value: m.account_plan_count_of({
							count: formatCount(status.topic_count),
							max: formatCount(status.max_topic_count)
						})
					},
					{
						name: m.account_plan_messages_today(),
						value:
							status.max_daily_message_count === null
								? formatCount(status.today_message_count)
								: m.account_plan_count_of({
										count: formatCount(status.today_message_count),
										max: formatCount(status.max_daily_message_count)
									})
					}
				]}
			/>
			{#if pausedCount > 0}
				<Notice tone="warning" data-testid="plan-paused">
					{sells
						? m.account_plan_paused({ count: pausedCount, max: status.max_topic_count })
						: m.account_plan_paused_unsold({ count: pausedCount, max: status.max_topic_count })}
				</Notice>
			{/if}
			{#if confirming === 'waiting'}
				<Busy message={m.account_plan_waiting()} />
			{:else if confirming === 'done'}
				<Notice tone="accent" role="status">{m.account_plan_welcome()}</Notice>
			{:else if confirming === 'slow'}
				<Notice tone="warning" role="status">{m.account_plan_slow()}</Notice>
			{/if}
			{#if pro}
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					<ParaglideMessage message={m.account_plan_manage} inputs={{ host: 'link.com' }}>
						{#snippet link({ children }: Markup)}<a
								class="link-quiet"
								href="https://link.com"
								target="_blank"
								rel="noopener noreferrer"
							>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</p>
			{:else if sells && monthlyUrl !== null && yearlyUrl !== null}
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					{m.account_plan_pitch({
						topics: formatCount(PRO.topics),
						messages: formatCount(PRO.messagesPerDay),
						days: keptDays,
						devices: formatCount(PRO.devices)
					})}
				</p>
				<div class="flex flex-wrap items-center gap-4">
					<Button href={checkoutUrl(yearlyUrl, status)} data-testid="buy-yearly">
						<Sparkles strokeWidth={1.5} aria-hidden="true" />
						{m.account_plan_buy_yearly({ price: formatEuros(PRO.priceYearly) })}
					</Button>
					<Button variant="outline" href={checkoutUrl(monthlyUrl, status)} data-testid="buy-monthly">
						{m.account_plan_buy_monthly({ price: formatEuros(PRO.price) })}
					</Button>
				</div>
				<p class="font-sans text-xs leading-relaxed text-fg-muted">{m.account_plan_checkout_note()}</p>
			{/if}
		{/if}
	</div>
</Panel>
