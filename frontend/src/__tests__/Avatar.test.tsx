import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import { Avatar } from '../components/Avatar';

describe('Avatar', () => {
  it('renders initials when no src is provided', () => {
    render(<Avatar name="Rishabh Mishra" />);
    expect(screen.getByText('RM')).toBeInTheDocument();
  });

  it('renders AI badge when isAi is true', () => {
    render(<Avatar name="NexChat AI" isAi />);
    expect(screen.getByText('AI')).toBeInTheDocument();
  });
});
