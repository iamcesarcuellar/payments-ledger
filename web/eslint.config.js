import js from '@eslint/js'
import reactHooks from 'eslint-plugin-react-hooks'
import globals from 'globals'
import tseslint from 'typescript-eslint'

/**
 * The panel's linter (make lint, ADR 148): the recommended rules of JavaScript, of TypeScript with its types, and of
 * React's hooks, every finding an error. Three rules of the product's own: a value that comes from the API as a code (a
 * status, a kind, a type, a reason, a role...) is never shown as it is, only through a translatable text (ADR 147);
 * every request goes through src/lib, where a write asked for twice while on its way is sent once (ADR 146); and no
 * HTML, code or address made of data reaches the page, so a value is always shown as the text it is (ADR 169).
 */
const NO_HTML_FROM_DATA = [
  {
    selector: 'JSXAttribute[name.name=/^(dangerouslySetInnerHTML|srcDoc)$/]',
    message: 'The panel inserts no HTML: a value is shown as text, which React escapes.',
  },
  {
    selector: 'MemberExpression[property.name=/^(innerHTML|outerHTML)$/]',
    message: 'The panel inserts no HTML: a value is shown as text, which React escapes.',
  },
  {
    selector: 'CallExpression[callee.property.name=/^(insertAdjacentHTML|createContextualFragment|parseFromString)$/]',
    message: 'The panel inserts no HTML: a value is shown as text, which React escapes.',
  },
  {
    selector: 'CallExpression[callee.object.name="document"][callee.property.name=/^(write|writeln)$/]',
    message: 'The panel inserts no HTML: a value is shown as text, which React escapes.',
  },
  {
    // On any element, these name an address; action does on an element of the page's own, and on a component of the
    // panel's may be anything else, such as what an empty state offers to do.
    selector:
      'JSXAttribute[name.name=/^(href|src|srcSet|formAction|xlinkHref)$/][value.type="JSXExpressionContainer"], JSXOpeningElement[name.name=/^[a-z]/] > JSXAttribute[name.name="action"][value.type="JSXExpressionContainer"]',
    message: 'An address in the page is written in the code: one made of data could run as a javascript: address.',
  },
  {
    selector:
      ':matches(CallExpression[callee.object.name="location"], CallExpression[callee.object.property.name="location"])[callee.property.name=/^(assign|replace)$/], AssignmentExpression[left.object.name="location"], AssignmentExpression[left.object.property.name="location"], AssignmentExpression[left.property.name="location"], CallExpression[callee.object.name="window"][callee.property.name="open"]',
    message: 'The panel moves between its own routes with the router, never to an address made of data.',
  },
]
export default tseslint.config(
  { ignores: ['dist', 'coverage', 'test-results', 'playwright-report'] },
  js.configs.recommended,
  tseslint.configs.recommendedTypeChecked,
  {
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.app.json', './tsconfig.node.json', './tsconfig.tests.json'],
        tsconfigRootDir: import.meta.dirname,
      },
    },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    languageOptions: { globals: globals.browser },
    plugins: { 'react-hooks': reactHooks },
    rules: {
      ...reactHooks.configs.recommended.rules,
      'no-restricted-syntax': [
        'error',
        {
          selector:
            ':matches(JSXElement:not([openingElement.name.name="code"]), JSXFragment) > JSXExpressionContainer > MemberExpression[property.name=/^(status|kind|type|reason|role|outcome|side|purpose|origin|closedHow|cause|rejectionReason|entryKind|eventType|concept|tax|direction|disabledReason|cancelReason|creditedTo|holderKind|keyType|accountType|normalSide|balanceConstraint)$/]',
          // An identifier of a contract or a standard (an event type, an ISO 20022 message), the same in every
          // language, is shown as code, inside <code>, and only beside its translated name where it has one.
          message: 'A code that comes from the API is shown through its translatable text, never as it is.',
        },
        ...NO_HTML_FROM_DATA,
      ],
      'no-eval': 'error',
      'no-new-func': 'error',
      'no-script-url': 'error',
      // Every request goes through src/lib (api.ts, simulator.ts): there a write asked for twice while on its way is
      // sent once (ADR 146).
      'no-restricted-globals': [
        'error',
        { name: 'fetch', message: 'Requests go through src/lib/api.ts or src/lib/simulator.ts, never fetch directly.' },
      ],
    },
  },
  {
    files: ['src/lib/**/*.ts'],
    rules: { 'no-restricted-globals': 'off' },
  },
  {
    files: ['e2e/**/*.ts', 'captures/**/*.ts', '*.config.ts', 'eslint.config.js'],
    languageOptions: { globals: globals.node },
  },
  // This file is JavaScript that no TypeScript project includes: the rules that need types do not apply to it.
  {
    files: ['eslint.config.js'],
    extends: [tseslint.configs.disableTypeChecked],
  },
)
