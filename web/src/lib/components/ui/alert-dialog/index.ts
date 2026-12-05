import { AlertDialog as AlertDialogPrimitive } from 'bits-ui';
import Content from './alert-dialog-content.svelte';

// shadcn-svelte's alert dialog, cut to what whsp uses: the content brings its own portal and overlay; the rest are bits-ui's parts,
// styled where they're used.
const Root = AlertDialogPrimitive.Root;
const Title = AlertDialogPrimitive.Title;
const Description = AlertDialogPrimitive.Description;
const Action = AlertDialogPrimitive.Action;
const Cancel = AlertDialogPrimitive.Cancel;

export { Action, Cancel, Content, Description, Root, Title };
