<script lang="ts">
	import ArrowDown from '@lucide/svelte/icons/arrow-down';
	import ArrowUp from '@lucide/svelte/icons/arrow-up';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import type { AdminAccount, AdminAccountList } from '$lib/api/client';
	import { api, session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';
	import { signInHref } from '$lib/app/returnTo';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { formatCount } from '$lib/site/plans';

	// The server's admin (`WHSP_ADMIN_EMAIL`): every account with its plan, when it's due, and how many messages it sent, never what
	// they said (docs/PROTOCOL.md §6, Plans). Anyone else gets a 404 from the server, which reads as "not found" here.
	let list = $state<AdminAccountList | null>(null);
	let error = $state<string | null>(null);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
	});

	$effect(() => {
		const token = session.status === 'unlocked' ? session.liveToken : null;
		if (token === null) return;
		api.adminAccounts(token).then(
			(answer) => (list = answer),
			(caught: unknown) => (error = errorMessage(caught, 'load'))
		);
	});

	interface Column {
		key: keyof AdminAccount;
		label: () => string;
		numeric: boolean;
	}
	const columns: Column[] = [
		{ key: 'email', label: m.admin_column_email, numeric: false },
		{ key: 'plan', label: m.admin_column_plan, numeric: false },
		{ key: 'plan_ends_at_ms', label: m.admin_column_due, numeric: false },
		{ key: 'last_active_at_ms', label: m.admin_column_active, numeric: false },
		{ key: 'topic_count', label: m.admin_column_topics, numeric: true },
		{ key: 'device_count', label: m.admin_column_devices, numeric: true },
		{ key: 'day_message_count', label: m.admin_column_day, numeric: true },
		{ key: 'week_message_count', label: m.admin_column_week, numeric: true },
		{ key: 'month_message_count', label: m.admin_column_month, numeric: true }
	];

	let sortBy = $state<keyof AdminAccount>('month_message_count');
	let descending = $state(true);

	const rows = $derived.by(() => {
		const accounts = [...(list?.accounts ?? [])];
		accounts.sort((a, b) => {
			const x = a[sortBy];
			const y = b[sortBy];
			// Nothing (never paid, never seen) sorts last whichever way.
			if (x === null || y === null) return x === y ? 0 : x === null ? 1 : -1;
			const order = x < y ? -1 : x > y ? 1 : 0;
			return descending ? -order : order;
		});
		return accounts;
	});

	function sort(key: keyof AdminAccount) {
		if (sortBy === key) descending = !descending;
		else {
			sortBy = key;
			descending = key !== 'email';
		}
	}

	function day(ms: number | null): string {
		return ms === null
			? '—'
			: new Date(ms).toLocaleDateString(dateLocale(), { day: 'numeric', month: 'short', year: 'numeric' });
	}

	function plan(account: AdminAccount): string {
		if (account.plan === 'free') return m.admin_plan_free();
		const interval = account.interval === 'year' ? m.admin_interval_year() : m.admin_interval_month();
		return account.renews ? m.admin_plan_pro_renews({ interval }) : m.admin_plan_pro_ending({ interval });
	}

	function money(cents: number | null, currency: string | null): string {
		if (cents === null || currency === null) return '—';
		return new Intl.NumberFormat(dateLocale(), { style: 'currency', currency: currency.toUpperCase() }).format(
			cents / 100
		);
	}
</script>

<svelte:head><title>{m.page_title({ page: m.admin_title() })}</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="grid grid-cols-[minmax(0,1fr)] gap-8">
		<PageHeading title={m.admin_title()}>{m.admin_intro()}</PageHeading>
		<FormAlert message={error} />
		{#if list === null && error === null}
			<Busy message={m.admin_loading()} />
		{:else if list !== null}
			{@const t = list.totals}
			<Panel label={m.admin_totals_panel()} active={false} data-testid="admin-totals">
				<dl class="grid grid-cols-2 gap-x-6 gap-y-2 font-mono text-xs sm:grid-cols-3">
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_totals_accounts()}</dt>
						<dd class="tabular-nums">{formatCount(t.account_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_totals_pro()}</dt>
						<dd class="tabular-nums">{formatCount(t.pro_account_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_totals_split()}</dt>
						<dd class="tabular-nums">
							{m.admin_totals_split_value({
								monthly: formatCount(t.monthly_count),
								yearly: formatCount(t.yearly_count)
							})}
						</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_column_topics()}</dt>
						<dd class="tabular-nums">{formatCount(t.topic_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_column_devices()}</dt>
						<dd class="tabular-nums">{formatCount(t.device_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_column_day()}</dt>
						<dd class="tabular-nums">{formatCount(t.day_message_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_column_week()}</dt>
						<dd class="tabular-nums">{formatCount(t.week_message_count)}</dd>
					</div>
					<div class="flex justify-between gap-3">
						<dt class="text-fg-muted">{m.admin_column_month()}</dt>
						<dd class="tabular-nums">{formatCount(t.month_message_count)}</dd>
					</div>
				</dl>
			</Panel>

			<div class="overflow-x-auto border border-hairline bg-surface">
				<table class="w-full font-mono text-xs" data-testid="admin-accounts">
					<caption class="sr-only">{m.admin_table_caption()}</caption>
					<thead>
						<tr class="border-b border-hairline text-fg-muted">
							{#each columns as column (column.key)}
								<th
									scope="col"
									class={['px-3 py-2 font-medium whitespace-nowrap', column.numeric ? 'text-right' : 'text-left']}
									aria-sort={sortBy === column.key ? (descending ? 'descending' : 'ascending') : 'none'}
								>
									<button
										type="button"
										class="inline-flex items-center gap-1 outline-none hover:text-fg focus-visible:ring-1 focus-visible:ring-phosphor"
										onclick={() => sort(column.key)}
									>
										{column.label()}
										{#if sortBy === column.key}
											{#if descending}<ArrowDown class="size-3" strokeWidth={1.5} aria-hidden="true" />{:else}<ArrowUp
													class="size-3"
													strokeWidth={1.5}
													aria-hidden="true"
												/>{/if}
										{/if}
									</button>
								</th>
							{/each}
						</tr>
					</thead>
					<tbody>
						{#each rows as account (account.id)}
							<tr class="border-b border-dashed border-hairline last:border-b-0">
								<td class="px-3 py-2">{account.email}</td>
								<td class={['px-3 py-2 whitespace-nowrap', account.plan === 'pro' ? 'text-phosphor' : 'text-fg-muted']}>
									{plan(account)}
								</td>
								<td class="px-3 py-2 whitespace-nowrap">{day(account.plan_ends_at_ms)}</td>
								<td class="px-3 py-2 whitespace-nowrap">{day(account.last_active_at_ms)}</td>
								<td class="px-3 py-2 text-right tabular-nums">{formatCount(account.topic_count)}</td>
								<td class="px-3 py-2 text-right tabular-nums">{formatCount(account.device_count)}</td>
								<td class="px-3 py-2 text-right tabular-nums">{formatCount(account.day_message_count)}</td>
								<td class="px-3 py-2 text-right tabular-nums">{formatCount(account.week_message_count)}</td>
								<td class="px-3 py-2 text-right tabular-nums">{formatCount(account.month_message_count)}</td>
							</tr>
						{/each}
					</tbody>
				</table>
			</div>

			{#if list.unmatched_payments.length > 0}
				<Panel label={m.admin_unmatched_panel()} active={false} data-testid="admin-unmatched">
					<div class="grid gap-3">
						<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.admin_unmatched_explainer()}</p>
						<ul class="grid gap-1 font-mono text-xs">
							{#each list.unmatched_payments as payment (payment.id)}
								<li class="flex flex-wrap justify-between gap-3">
									<span translate="no">{payment.customer_id ?? payment.id}</span>
									<span>{money(payment.amount_cents, payment.currency)} · {day(payment.paid_at_ms)}</span>
								</li>
							{/each}
						</ul>
					</div>
				</Panel>
			{/if}
		{/if}
	</div>
{:else}
	<h1 class="sr-only">{m.admin_title()}</h1>
	<Busy message={m.account_opening_sign_in()} />
{/if}
