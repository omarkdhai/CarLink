import { afterEach, beforeAll, describe, expect, test, vi } from 'vitest'
import { useState } from 'react'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/lib/i18n'
import { orderApi } from '@/services/orderApi'
import { ApiRequestError } from '@/services/errors'
import { PromoCodeField, type AppliedPromo } from '@/features/order/PromoCodeField'

/** The field inside a tiny host that keeps the applied code, like the order page. */
function Host() {
  const [promo, setPromo] = useState<AppliedPromo | null>(null)
  const discount = promo ? Math.round(29 * promo.percentOff) / 100 : 0
  return (
    <QueryClientProvider client={new QueryClient({ defaultOptions: { mutations: { retry: false } } })}>
      <PromoCodeField
        items={[{ stickerPackage: 'SINGLE', quantity: 1 }]}
        applied={promo}
        discount={discount}
        eligible
        onApplied={setPromo}
        onRemove={() => setPromo(null)}
      />
    </QueryClientProvider>
  )
}

describe('PromoCodeField', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('en')
  })
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  test('applies a valid code and shows the discount, then removes it', async () => {
    const check = vi.spyOn(orderApi, 'checkPromo').mockResolvedValue({
      code: 'WELCOME20', percentOff: 20, subtotal: 29, discount: 5.8, deliveryFee: 7, total: 30.2,
    })
    render(<Host />)

    fireEvent.change(screen.getByLabelText('Promo code'), { target: { value: ' welcome20 ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))

    expect(await screen.findByText('5.80 TND off the sticker price')).toBeInTheDocument()
    expect(screen.getByText('WELCOME20')).toBeInTheDocument()
    expect(check).toHaveBeenCalledWith('WELCOME20', [{ stickerPackage: 'SINGLE', quantity: 1 }])

    fireEvent.click(screen.getByRole('button', { name: 'Remove the promo code' }))
    expect(screen.getByLabelText('Promo code')).toBeInTheDocument()
  })

  test('explains why a code is refused', async () => {
    vi.spyOn(orderApi, 'checkPromo').mockRejectedValue(
      new ApiRequestError(400, 'PROMO_EXPIRED', 'expired'),
    )
    render(<Host />)

    fireEvent.change(screen.getByLabelText('Promo code'), { target: { value: 'OLDCODE' } })
    fireEvent.click(screen.getByRole('button', { name: 'Apply' }))

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('This promo code has expired.'))
  })

  test('the Apply button waits for a code', () => {
    render(<Host />)
    expect(screen.getByRole('button', { name: 'Apply' })).toBeDisabled()
  })
})
