// No account, for real (docs/operations/cloud.md, ADR 253): the checks of the cloud environment run where there is no way
// to one, and nothing the repository runs (its code, its commands, the CI's workflows) names a credential, a profile or a
// secret of a cloud. The documents may: the one of the first deployment says what a person would need. No pattern here
// matches the text it is written with.
import { readFileSync } from 'node:fs'
import { networkInterfaces } from 'node:os'

// The variables that the clouds' programs, Terraform's providers among them, read an identity from.
const variable = new RegExp(
  [
    'AWS_(?:ACCESS|BEARER|CONFIG|CONTAINER|CREDENTIAL|DEFAULT_PROFILE|PROFILE|ROLE|SECRET|SECURITY|SESSION|SHARED|SSO|WEB_IDENTITY)',
    '(?:AZURE|ARM)_(?:CLIENT|SUBSCRIPTION|TENANT)',
    '(?:CLOUDSDK|GCLOUD|GCP|GOOGLE)_(?:[A-Z]+_)*(?:ACCOUNT|CREDENTIALS|KEY|TOKEN)',
    '(?:HCP_CLIENT|INFRACOST_API|TFE|TF)_(?:ID|KEY|SECRET|TOKEN)',
  ].join('|'),
)

const everywhere = [
  ["a cloud's credential variable", variable],
  ["a cloud's access key", /\b(?:AKIA|ASIA)[0-9A-Z]{16}\b/],
]

// What only some files can name: the arguments of Terraform, the commands, and the workflows.
const somewhere = [
  {
    in: /\.(?:tf|tfvars|hcl)$/,
    named: [
      ['an identity of a provider', /^\s*(?:access_key|secret_key|profile|shared_(?:config|credentials)_files?|assume_role(?:_with_\w+)?|web_identity_token\w*)\s*[={]/],
    ],
  },
  {
    in: /(?:^|\/)(?:Makefile|Dockerfile[^/]*|package\.json)$|\.(?:sh|ya?ml|mjs)$/,
    named: [
      ["a cloud's own program", /\b(?:aws (?:configure|ec2|ecr|eks|iam|kafka|kms|rds|s3|s3api|secretsmanager|sso|sts)|az (?:account|aks|login)|eksctl (?:create|get|utils)|gcloud (?:auth|config|container)) ?/],
      ["a cloud's own program", /amazon\/aws-[c]li/],
    ],
  },
  {
    in: /^\.github\//,
    named: [
      ['a secret', /\bsecrets\.(?!GITHUB_TOKEN\b)\w|\bsecrets\[|\bsecrets:\s*(?:inherit|$)|\(\s*secrets\s*\)/],
      ["a cloud's action", /\buses:\s*["']?(?:aws-actions|azure|google-github-actions)\//i],
      ["a cloud's identity", /\b(?:role-to-assume|workload_identity_provider|credentials_json|cli_config_credentials_[t]oken):/],
    ],
  },
  // The only workflow with an identity of its own is the one that would sign the images, with GitHub's (ADR 194).
  { in: /^\.github\/(?!workflows\/release\.yml$)/, named: [["an identity that a cloud could take", /\bid-token:\s*write\b/]] },
]

// Every place of some files that names one, as "file:line: what".
export function named(root, files) {
  return files
    .filter((file) => !file.endsWith('.md'))
    .flatMap((file) => {
      const patterns = [...everywhere, ...somewhere.filter((some) => some.in.test(file)).flatMap((some) => some.named)]
      const workflow = file.startsWith('.github/')
      return readFileSync(`${root}/${file}`, 'latin1')
        .split('\n')
        .flatMap((line, index) => {
          const read = workflow ? line.replace(/(?:^|\s)#.*$/, '') : line
          return patterns.filter(([, pattern]) => pattern.test(read)).map(([what]) => `${file}:${index + 1}: names ${what}`)
        })
    })
}

// What would let this process reach an account: a network, or a credential.
export function ways() {
  return [
    ...Object.keys(networkInterfaces())
      .filter((name) => name !== 'lo')
      .map((name) => `the network ${name}`),
    ...Object.keys(process.env)
      .filter((name) => variable.test(name))
      .map((name) => `the variable ${name}`),
  ]
}
