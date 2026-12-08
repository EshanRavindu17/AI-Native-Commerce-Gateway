import { cva } from 'class-variance-authority'
import type { ButtonHTMLAttributes } from 'react'
const styles = cva('action', {variants:{variant:{primary:'primary',quiet:'quiet'}}, defaultVariants:{variant:'primary'}})
export function Button({variant, ...props}:ButtonHTMLAttributes<HTMLButtonElement> & {variant?:'primary'|'quiet'}) {
  return <button {...props} className={styles({variant})}/>
}
