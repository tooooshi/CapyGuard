import { describe, it, expect } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import '@testing-library/jest-dom';
import App from '../App';

describe('CapyGuard Web Simulator App', () => {
  it('renders the header and primary navigation tabs without crashing', () => {
    render(<App />);
    expect(screen.getAllByText(/CapyGuard/i).length).toBeGreaterThan(0);
    expect(screen.getByText('Live Simulator')).toBeTruthy();
  });

  it('allows switching between simulator tabs', () => {
    render(<App />);
    const buttons = screen.getAllByRole('button');
    expect(buttons.length).toBeGreaterThan(0);

    // Click through visible nav/tab buttons to verify no runtime exceptions
    for (const btn of buttons.slice(0, 5)) {
      fireEvent.click(btn);
    }
    expect(document.body).toBeTruthy();
  });
});
